//go:build windows

package main

import (
	"image"
	"os/exec"
	"strings"
	"syscall"
	"unicode/utf16"
	"unsafe"
)

var (
	user32   = syscall.NewLazyDLL("user32.dll")
	gdi32    = syscall.NewLazyDLL("gdi32.dll")
	powrprof = syscall.NewLazyDLL("powrprof.dll")
	kernel32 = syscall.NewLazyDLL("kernel32.dll")

	procSetProcessDPIAware      = user32.NewProc("SetProcessDPIAware")
	procGetSystemMetrics        = user32.NewProc("GetSystemMetrics")
	procGetDC                   = user32.NewProc("GetDC")
	procReleaseDC               = user32.NewProc("ReleaseDC")
	procGetCursorPos            = user32.NewProc("GetCursorPos")
	procSetCursorPos            = user32.NewProc("SetCursorPos")
	procMouseEvent              = user32.NewProc("mouse_event")
	procKeybdEvent              = user32.NewProc("keybd_event")
	procSendInput               = user32.NewProc("SendInput")
	procLockWorkStation         = user32.NewProc("LockWorkStation")
	procOpenClipboard           = user32.NewProc("OpenClipboard")
	procCloseClipboard          = user32.NewProc("CloseClipboard")
	procEmptyClipboard          = user32.NewProc("EmptyClipboard")
	procSetClipboardData        = user32.NewProc("SetClipboardData")
	procCreateCompatibleDC      = gdi32.NewProc("CreateCompatibleDC")
	procDeleteDC                = gdi32.NewProc("DeleteDC")
	procCreateCompatibleBitmap  = gdi32.NewProc("CreateCompatibleBitmap")
	procSelectObject            = gdi32.NewProc("SelectObject")
	procDeleteObject            = gdi32.NewProc("DeleteObject")
	procBitBlt                  = gdi32.NewProc("BitBlt")
	procGetDIBits               = gdi32.NewProc("GetDIBits")
	procSetSuspendState         = powrprof.NewProc("SetSuspendState")
	procGlobalAlloc             = kernel32.NewProc("GlobalAlloc")
	procGlobalLock              = kernel32.NewProc("GlobalLock")
	procGlobalUnlock            = kernel32.NewProc("GlobalUnlock")
)

const (
	smCxScreen = 0
	smCyScreen = 1
	srccopy    = 0x00CC0020
	biRGB      = 0
	dibRGB     = 0

	mouseEventLeftDown   = 0x0002
	mouseEventLeftUp     = 0x0004
	mouseEventRightDown  = 0x0008
	mouseEventRightUp    = 0x0010
	mouseEventMiddleDown = 0x0020
	mouseEventMiddleUp   = 0x0040
	mouseEventWheel      = 0x0800

	keyEventKeyUp   = 0x0002
	keyEventUnicode = 0x0004
	inputKeyboard   = 1

	cfUnicodeText = 13
	gmemMoveable  = 0x0002
)

type point struct {
	X int32
	Y int32
}

type bitmapInfoHeader struct {
	BiSize          uint32
	BiWidth         int32
	BiHeight        int32
	BiPlanes        uint16
	BiBitCount      uint16
	BiCompression   uint32
	BiSizeImage     uint32
	BiXPelsPerMeter int32
	BiYPelsPerMeter int32
	BiClrUsed       uint32
	BiClrImportant  uint32
}

type keybdInput struct {
	WVk         uint16
	WScan       uint16
	DwFlags     uint32
	Time        uint32
	DwExtraInfo uintptr
}

type winInput struct {
	Type uint32
	_    uint32
	Ki   keybdInput
	_    [8]byte
}

func InitDPI() {
	procSetProcessDPIAware.Call()
}

func GetScreenSize() (int, int) {
	w, _, _ := procGetSystemMetrics.Call(smCxScreen)
	h, _, _ := procGetSystemMetrics.Call(smCyScreen)
	if w == 0 || h == 0 {
		return 1920, 1080
	}
	return int(w), int(h)
}

func CaptureScreen() (*image.RGBA, int, int) {
	w, h := GetScreenSize()
	hdcScreen, _, _ := procGetDC.Call(0)
	if hdcScreen == 0 {
		return nil, w, h
	}
	defer procReleaseDC.Call(0, hdcScreen)

	hdcMem, _, _ := procCreateCompatibleDC.Call(hdcScreen)
	if hdcMem == 0 {
		return nil, w, h
	}
	defer procDeleteDC.Call(hdcMem)

	hbmp, _, _ := procCreateCompatibleBitmap.Call(hdcScreen, uintptr(w), uintptr(h))
	if hbmp == 0 {
		return nil, w, h
	}
	defer procDeleteObject.Call(hbmp)

	oldObj, _, _ := procSelectObject.Call(hdcMem, hbmp)
	defer procSelectObject.Call(hdcMem, oldObj)

	procBitBlt.Call(hdcMem, 0, 0, uintptr(w), uintptr(h), hdcScreen, 0, 0, srccopy)

	var bi bitmapInfoHeader
	bi.BiSize = uint32(unsafe.Sizeof(bi))
	bi.BiWidth = int32(w)
	bi.BiHeight = -int32(h) // top-down
	bi.BiPlanes = 1
	bi.BiBitCount = 32
	bi.BiCompression = biRGB

	buf := make([]byte, w*h*4)
	procGetDIBits.Call(
		hdcMem,
		hbmp,
		0,
		uintptr(h),
		uintptr(unsafe.Pointer(&buf[0])),
		uintptr(unsafe.Pointer(&bi)),
		dibRGB,
	)

	// Convert BGRA -> RGBA in place
	for i := 0; i < len(buf); i += 4 {
		buf[i], buf[i+2] = buf[i+2], buf[i]
		buf[i+3] = 255
	}

	img := &image.RGBA{
		Pix:    buf,
		Stride: w * 4,
		Rect:   image.Rect(0, 0, w, h),
	}
	return img, w, h
}

func MoveMouseRel(dx, dy int) {
	var pt point
	procGetCursorPos.Call(uintptr(unsafe.Pointer(&pt)))
	procSetCursorPos.Call(uintptr(int(pt.X)+dx), uintptr(int(pt.Y)+dy))
}

func MoveMouseAbs(x, y int) {
	procSetCursorPos.Call(uintptr(x), uintptr(y))
}

func MouseClick(button string, double bool) {
	var down, up uintptr
	switch strings.ToLower(button) {
	case "right":
		down, up = mouseEventRightDown, mouseEventRightUp
	case "middle":
		down, up = mouseEventMiddleDown, mouseEventMiddleUp
	default:
		down, up = mouseEventLeftDown, mouseEventLeftUp
	}
	procMouseEvent.Call(down, 0, 0, 0, 0)
	procMouseEvent.Call(up, 0, 0, 0, 0)
	if double {
		procMouseEvent.Call(down, 0, 0, 0, 0)
		procMouseEvent.Call(up, 0, 0, 0, 0)
	}
}

func MouseClickAt(x, y int, button string, double bool) {
	MoveMouseAbs(x, y)
	MouseClick(button, double)
}

func MouseScroll(dy int) {
	delta := int32(dy * 120)
	procMouseEvent.Call(mouseEventWheel, 0, 0, uintptr(uint32(delta)), 0)
}

func SendText(text string) {
	if text == "" {
		return
	}
	encoded := utf16.Encode([]rune(text))
	inputs := make([]winInput, 0, len(encoded)*2)
	for _, code := range encoded {
		inputs = append(inputs,
			winInput{
				Type: inputKeyboard,
				Ki: keybdInput{
					WScan:   code,
					DwFlags: keyEventUnicode,
				},
			},
			winInput{
				Type: inputKeyboard,
				Ki: keybdInput{
					WScan:   code,
					DwFlags: keyEventUnicode | keyEventKeyUp,
				},
			},
		)
	}
	if len(inputs) > 0 {
		procSendInput.Call(
			uintptr(len(inputs)),
			uintptr(unsafe.Pointer(&inputs[0])),
			unsafe.Sizeof(inputs[0]),
		)
	}
}

var vkMap = map[string]byte{
	"backspace": 0x08, "tab": 0x09, "enter": 0x0D, "return": 0x0D,
	"shift": 0x10, "ctrl": 0x11, "control": 0x11, "alt": 0x12,
	"capslock": 0x14, "esc": 0x1B, "escape": 0x1B, "space": 0x20,
	"pageup": 0x21, "pagedown": 0x22, "end": 0x23, "home": 0x24,
	"left": 0x25, "up": 0x26, "right": 0x27, "down": 0x28,
	"printscreen": 0x2C, "insert": 0x2D, "delete": 0x2E, "del": 0x2E,
	"win": 0x5B, "winleft": 0x5B, "lwin": 0x5B,
	"f1": 0x70, "f2": 0x71, "f3": 0x72, "f4": 0x73,
	"f5": 0x74, "f6": 0x75, "f7": 0x76, "f8": 0x77,
	"f9": 0x78, "f10": 0x79, "f11": 0x7A, "f12": 0x7B,
	"plus": 0xBB, "equal": 0xBB, "minus": 0xBD, "-": 0xBD,
}

func resolveVK(key string) (byte, bool) {
	k := strings.ToLower(strings.TrimSpace(key))
	if vk, ok := vkMap[k]; ok {
		return vk, true
	}
	if len(k) == 1 {
		c := k[0]
		if c >= 'a' && c <= 'z' {
			return c - 'a' + 'A', true
		}
		if c >= '0' && c <= '9' {
			return c, true
		}
	}
	return 0, false
}

func SendKey(key string) {
	if vk, ok := resolveVK(key); ok {
		procKeybdEvent.Call(uintptr(vk), 0, 0, 0)
		procKeybdEvent.Call(uintptr(vk), 0, keyEventKeyUp, 0)
	}
}

func SendShortcut(keys []string) {
	vks := make([]byte, 0, len(keys))
	for _, k := range keys {
		if vk, ok := resolveVK(k); ok {
			vks = append(vks, vk)
		}
	}
	for _, vk := range vks {
		procKeybdEvent.Call(uintptr(vk), 0, 0, 0)
	}
	for i := len(vks) - 1; i >= 0; i-- {
		procKeybdEvent.Call(uintptr(vks[i]), 0, keyEventKeyUp, 0)
	}
}

func HandleMedia(action string) {
	var vk byte
	switch action {
	case "play_pause":
		vk = 0xB3
	case "next":
		vk = 0xB0
	case "prev":
		vk = 0xB1
	case "vol_up":
		vk = 0xAF
	case "vol_down":
		vk = 0xAE
	case "mute":
		vk = 0xAD
	}
	if vk != 0 {
		procKeybdEvent.Call(uintptr(vk), 0, 0, 0)
		procKeybdEvent.Call(uintptr(vk), 0, keyEventKeyUp, 0)
	}
}

func HandlePower(action string) {
	switch action {
	case "lock":
		procLockWorkStation.Call()
	case "sleep":
		procSetSuspendState.Call(0, 1, 0)
	case "restart":
		_ = exec.Command("shutdown", "/r", "/t", "2").Start()
	case "shutdown":
		_ = exec.Command("shutdown", "/s", "/t", "2").Start()
	}
}

func CopyToClipboard(text string) {
	u16 := utf16.Encode([]rune(text + "\x00"))
	size := uintptr(len(u16) * 2)
	hMem, _, _ := procGlobalAlloc.Call(gmemMoveable, size)
	if hMem == 0 {
		return
	}
	ptr, _, _ := procGlobalLock.Call(hMem)
	if ptr == 0 {
		return
	}
	dst := unsafe.Slice((*uint16)(unsafe.Pointer(ptr)), len(u16))
	copy(dst, u16)
	procGlobalUnlock.Call(hMem)

	ok, _, _ := procOpenClipboard.Call(0)
	if ok != 0 {
		procEmptyClipboard.Call()
		procSetClipboardData.Call(cfUnicodeText, hMem)
		procCloseClipboard.Call()
	}
}
