//go:build windows

package main

import (
	"bufio"
	"bytes"
	"encoding/binary"
	"encoding/json"
	"fmt"
	"image"
	"image/jpeg"
	"net"
	"os"
	"strings"
	"sync"
	"time"
)

var (
	pinMu      sync.RWMutex
	currentPin = "1234"
)

func getPin() string {
	pinMu.RLock()
	defer pinMu.RUnlock()
	return currentPin
}

func setPin(p string) {
	pinMu.Lock()
	defer pinMu.Unlock()
	currentPin = strings.TrimSpace(p)
}

func getLocalIP() string {
	conn, err := net.Dial("udp", "8.8.8.8:80")
	if err != nil {
		return "127.0.0.1"
	}
	defer conn.Close()
	addr := conn.LocalAddr().(*net.UDPAddr)
	return addr.IP.String()
}

type incomingMsg struct {
	Type   string   `json:"type"`
	Pin    string   `json:"pin"`
	Dx     int      `json:"dx"`
	Dy     int      `json:"dy"`
	X      int      `json:"x"`
	Y      int      `json:"y"`
	Button string   `json:"button"`
	Double bool     `json:"double"`
	Text   string   `json:"text"`
	Key    string   `json:"key"`
	Keys   []string `json:"keys"`
	Action string   `json:"action"`

	Quality  int `json:"quality"`
	MaxWidth int `json:"max_width"`
	Fps      int `json:"fps"`
}

func resizeBilinear(src *image.RGBA, dstW, dstH int) *image.RGBA {
	srcW := src.Bounds().Dx()
	srcH := src.Bounds().Dy()
	if dstW <= 0 || dstH <= 0 || (dstW == srcW && dstH == srcH) {
		return src
	}
	dst := image.NewRGBA(image.Rect(0, 0, dstW, dstH))
	xRatio := float64(srcW) / float64(dstW)
	yRatio := float64(srcH) / float64(dstH)
	for y := 0; y < dstH; y++ {
		sy := int(float64(y) * yRatio)
		if sy >= srcH {
			sy = srcH - 1
		}
		srcRow := sy * src.Stride
		dstRow := y * dst.Stride
		for x := 0; x < dstW; x++ {
			sx := int(float64(x) * xRatio)
			if sx >= srcW {
				sx = srcW - 1
			}
			si := srcRow + sx*4
			di := dstRow + x*4
			dst.Pix[di] = src.Pix[si]
			dst.Pix[di+1] = src.Pix[si+1]
			dst.Pix[di+2] = src.Pix[si+2]
			dst.Pix[di+3] = 255
		}
	}
	return dst
}

func handleControlClient(conn net.Conn) {
	defer conn.Close()
	if tc, ok := conn.(*net.TCPConn); ok {
		_ = tc.SetNoDelay(true)
	}

	scanner := bufio.NewScanner(conn)
	scanner.Buffer(make([]byte, 64*1024), 1024*1024)
	authenticated := false

	for scanner.Scan() {
		line := strings.TrimSpace(scanner.Text())
		if line == "" {
			continue
		}
		var msg incomingMsg
		if err := json.Unmarshal([]byte(line), &msg); err != nil {
			continue
		}

		if !authenticated {
			if msg.Type == "auth" && msg.Pin == getPin() {
				authenticated = true
				hostname, _ := os.Hostname()
				sw, sh := GetScreenSize()
				resp, _ := json.Marshal(map[string]any{
					"status":   "ok",
					"hostname": hostname,
					"screen_w": sw,
					"screen_h": sh,
				})
				_, _ = conn.Write(append(resp, '\n'))
				SetStatusText("الحالة: متصل بالهاتف (" + conn.RemoteAddr().String() + ")")
			} else {
				resp, _ := json.Marshal(map[string]any{
					"status":  "error",
					"message": "رمز PIN غير صحيح",
				})
				_, _ = conn.Write(append(resp, '\n'))
				return
			}
			continue
		}

		switch msg.Type {
		case "mouse_move":
			MoveMouseRel(msg.Dx, msg.Dy)
		case "mouse_move_abs":
			MoveMouseAbs(msg.X, msg.Y)
		case "mouse_click":
			MouseClick(msg.Button, msg.Double)
		case "mouse_click_at":
			MouseClickAt(msg.X, msg.Y, msg.Button, msg.Double)
		case "mouse_scroll":
			MouseScroll(msg.Dy)
		case "text":
			SendText(msg.Text)
		case "key":
			SendKey(msg.Key)
		case "shortcut":
			SendShortcut(msg.Keys)
		case "media":
			HandleMedia(msg.Action)
		case "power":
			HandlePower(msg.Action)
		}
	}

	if authenticated {
		SetStatusText("الحالة: جاهز للاتصال من تطبيق الأندرويد")
	}
}

func handleStreamClient(conn net.Conn) {
	defer conn.Close()
	if tc, ok := conn.(*net.TCPConn); ok {
		_ = tc.SetNoDelay(true)
	}
	_ = conn.SetReadDeadline(time.Now().Add(5 * time.Second))
	reader := bufio.NewReader(conn)
	line, err := reader.ReadString('\n')
	if err != nil {
		return
	}
	_ = conn.SetReadDeadline(time.Time{})

	var msg incomingMsg
	if err := json.Unmarshal([]byte(strings.TrimSpace(line)), &msg); err != nil {
		return
	}
	if msg.Type != "auth" || msg.Pin != getPin() {
		return
	}

	quality := msg.Quality
	if quality <= 0 || quality > 95 {
		quality = 55
	}
	maxWidth := msg.MaxWidth
	if maxWidth <= 0 {
		maxWidth = 960
	}
	fps := msg.Fps
	if fps < 5 {
		fps = 15
	} else if fps > 25 {
		fps = 25
	}
	interval := time.Second / time.Duration(fps)

	var buf bytes.Buffer
	header := make([]byte, 12)
	for {
		t0 := time.Now()
		img, origW, origH := CaptureScreen()
		if img == nil {
			time.Sleep(100 * time.Millisecond)
			continue
		}
		outImg := img
		if origW > maxWidth {
			dstH := int(float64(origH) * float64(maxWidth) / float64(origW))
			outImg = resizeBilinear(img, maxWidth, dstH)
		}
		buf.Reset()
		if err := jpeg.Encode(&buf, outImg, &jpeg.Options{Quality: quality}); err != nil {
			return
		}
		frame := buf.Bytes()
		binary.BigEndian.PutUint32(header[0:4], uint32(len(frame)))
		binary.BigEndian.PutUint32(header[4:8], uint32(origW))
		binary.BigEndian.PutUint32(header[8:12], uint32(origH))

		if _, err := conn.Write(header); err != nil {
			return
		}
		if _, err := conn.Write(frame); err != nil {
			return
		}

		elapsed := time.Since(t0)
		if elapsed < interval {
			time.Sleep(interval - elapsed)
		}
	}
}

func startUDPDiscovery(tcpPort, discoveryPort int) {
	addr := net.UDPAddr{Port: discoveryPort, IP: net.IPv4zero}
	udp, err := net.ListenUDP("udp", &addr)
	if err != nil {
		return
	}
	defer udp.Close()

	buf := make([]byte, 1024)
	for {
		n, remote, err := udp.ReadFromUDP(buf)
		if err != nil {
			continue
		}
		if strings.TrimSpace(string(buf[:n])) == "PC_REMOTE_DISCOVER" {
			hostname, _ := os.Hostname()
			reply, _ := json.Marshal(map[string]any{
				"name": hostname,
				"port": tcpPort,
			})
			_, _ = udp.WriteToUDP(reply, remote)
		}
	}
}

func startTCPServer(port int, handler func(net.Conn)) {
	ln, err := net.Listen("tcp", fmt.Sprintf("0.0.0.0:%d", port))
	if err != nil {
		return
	}
	for {
		conn, err := ln.Accept()
		if err != nil {
			continue
		}
		go handler(conn)
	}
}

func main() {
	InitDPI()
	const controlPort = 8765
	const discoveryPort = 8766
	const streamPort = 8767

	go startUDPDiscovery(controlPort, discoveryPort)
	go startTCPServer(controlPort, handleControlClient)
	go startTCPServer(streamPort, handleStreamClient)

	localIP := getLocalIP()
	RunGUI(localIP, controlPort, getPin())
}
