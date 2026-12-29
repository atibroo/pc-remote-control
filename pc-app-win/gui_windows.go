//go:build windows

package main

import (
	"os/exec"
	"syscall"
	"unsafe"
)

var (
	procRegisterClassExW  = user32.NewProc("RegisterClassExW")
	procCreateWindowExW   = user32.NewProc("CreateWindowExW")
	procShowWindow        = user32.NewProc("ShowWindow")
	procUpdateWindow      = user32.NewProc("UpdateWindow")
	procGetMessageW       = user32.NewProc("GetMessageW")
	procTranslateMessage  = user32.NewProc("TranslateMessage")
	procDispatchMessageW  = user32.NewProc("DispatchMessageW")
	procDefWindowProcW    = user32.NewProc("DefWindowProcW")
	procPostQuitMessage   = user32.NewProc("PostQuitMessage")
	procSendMessageW      = user32.NewProc("SendMessageW")
	procSetWindowTextW    = user32.NewProc("SetWindowTextW")
	procGetWindowTextW    = user32.NewProc("GetWindowTextW")
	procMessageBoxW       = user32.NewProc("MessageBoxW")
	procLoadCursorW       = user32.NewProc("LoadCursorW")
	procGetModuleHandleW  = kernel32.NewProc("GetModuleHandleW")
	procCreateFontW       = gdi32.NewProc("CreateFontW")
	procGetStockObject    = gdi32.NewProc("GetStockObject")
)

const (
	wsOverlappedWindow = 0x00CF0000
	wsMaximizeBox      = 0x00010000
	wsThickFrame       = 0x00040000
	wsVisible          = 0x10000000
	wsChild            = 0x40000000
	wsTabStop          = 0x00010000
	wsBorder           = 0x00800000
	bsPushButton       = 0x00000000
	esCenter           = 0x0001
	wmCreate           = 0x0001
	wmDestroy          = 0x0002
	wmCommand          = 0x0111
	wmSetFont          = 0x0030
	swShow             = 5
	idcArrow           = 32512
	colorWindow        = 5
	mbOK               = 0x00000000
	mbIconInfo         = 0x00000040

	idPinEdit    = 101
	idSavePinBtn = 102
	idCopyIpBtn  = 103
	idFwBtn      = 104
)

type wndClassExW struct {
	CbSize        uint32
	Style         uint32
	LpfnWndProc   uintptr
	CbClsExtra    int32
	CbWndExtra    int32
	HInstance     uintptr
	HIcon         uintptr
	HCursor       uintptr
	HbrBackground uintptr
	LpszMenuName  *uint16
	LpszClassName *uint16
	HIconSm       uintptr
}

type msgStruct struct {
	HWnd    uintptr
	Message uint32
	WParam  uintptr
	LParam  uintptr
	Time    uint32
	Pt      point
}

var (
	hwndPinEdit     uintptr
	hwndStatusLabel uintptr
	uiFont          uintptr
	currentLocalIP  string
)

func u16Ptr(s string) *uint16 {
	p, _ := syscall.UTF16PtrFromString(s)
	return p
}

func SetStatusText(text string) {
	if hwndStatusLabel != 0 {
		procSetWindowTextW.Call(hwndStatusLabel, uintptr(unsafe.Pointer(u16Ptr(text))))
	}
}

func wndProc(hwnd uintptr, msg uint32, wParam, lParam uintptr) uintptr {
	switch msg {
	case wmCommand:
		id := int(wParam & 0xFFFF)
		switch id {
		case idSavePinBtn:
			buf := make([]uint16, 32)
			procGetWindowTextW.Call(hwndPinEdit, uintptr(unsafe.Pointer(&buf[0])), 32)
			newPin := syscall.UTF16ToString(buf)
			if newPin != "" {
				setPin(newPin)
				procMessageBoxW.Call(hwnd, uintptr(unsafe.Pointer(u16Ptr("تم حفظ رمز PIN الجديد: "+newPin))), uintptr(unsafe.Pointer(u16Ptr("تم الحفظ"))), mbOK|mbIconInfo)
			}
		case idCopyIpBtn:
			CopyToClipboard(currentLocalIP)
			procMessageBoxW.Call(hwnd, uintptr(unsafe.Pointer(u16Ptr("تم نسخ عنوان IP:\n"+currentLocalIP))), uintptr(unsafe.Pointer(u16Ptr("تم النسخ"))), mbOK|mbIconInfo)
		case idFwBtn:
			_ = exec.Command("netsh", "advfirewall", "firewall", "add", "rule", "name=PCRemoteServer", "dir=in", "action=allow", "protocol=TCP", "localport=8765,8767").Run()
			_ = exec.Command("netsh", "advfirewall", "firewall", "add", "rule", "name=PCRemoteDiscovery", "dir=in", "action=allow", "protocol=UDP", "localport=8766").Run()
			procMessageBoxW.Call(hwnd, uintptr(unsafe.Pointer(u16Ptr("تم إرسال أمر فتح المنافذ (8765, 8766, 8767) في جدار الحماية.\nإذا لم يعمل، شغّل البرنامج كمسؤول (Run as Administrator) مرة واحدة."))), uintptr(unsafe.Pointer(u16Ptr("جدار الحماية"))), mbOK|mbIconInfo)
		}
		return 0
	case wmDestroy:
		procPostQuitMessage.Call(0)
		return 0
	}
	ret, _, _ := procDefWindowProcW.Call(hwnd, uintptr(msg), wParam, lParam)
	return ret
}

func RunGUI(localIP string, port int, initialPin string) {
	currentLocalIP = localIP
	hInstance, _, _ := procGetModuleHandleW.Call(0)
	cursor, _, _ := procLoadCursorW.Call(0, idcArrow)

	className := u16Ptr("PCRemoteServerClass")
	wc := wndClassExW{
		CbSize:        uint32(unsafe.Sizeof(wndClassExW{})),
		LpfnWndProc:   syscall.NewCallback(wndProc),
		HInstance:     hInstance,
		HCursor:       cursor,
		HbrBackground: uintptr(colorWindow + 1),
		LpszClassName: className,
	}
	procRegisterClassExW.Call(uintptr(unsafe.Pointer(&wc)))

	style := uintptr(wsOverlappedWindow &^ wsMaximizeBox &^ wsThickFrame)
	hwnd, _, _ := procCreateWindowExW.Call(
		0,
		uintptr(unsafe.Pointer(className)),
		uintptr(unsafe.Pointer(u16Ptr("التحكم بالكمبيوتر - PC Remote Server"))),
		style,
		200, 150, 440, 340,
		0, 0, hInstance, 0,
	)

	uiFont, _, _ = procCreateFontW.Call(
		uintptr(uint32(0xFFFFFFEC)), // -20 height
		0, 0, 0, 400, 0, 0, 0, 1, 0, 0, 0, 0,
		uintptr(unsafe.Pointer(u16Ptr("Segoe UI"))),
	)

	createChild := func(cls, text string, st uintptr, x, y, w, h, id uintptr) uintptr {
		c, _, _ := procCreateWindowExW.Call(
			0,
			uintptr(unsafe.Pointer(u16Ptr(cls))),
			uintptr(unsafe.Pointer(u16Ptr(text))),
			wsChild|wsVisible|st,
			x, y, w, h,
			hwnd, id, hInstance, 0,
		)
		if uiFont != 0 {
			procSendMessageW.Call(c, wmSetFont, uiFont, 1)
		}
		return c
	}

	createChild("STATIC", "خادم التحكم بالكمبيوتر يعمل الآن!", 0, 24, 18, 380, 28, 0)
	hwndStatusLabel = createChild("STATIC", "الحالة: جاهز للاتصال من تطبيق الأندرويد", 0, 24, 50, 380, 24, 0)
	createChild("STATIC", "عنوان IP:  "+localIP, 0, 24, 88, 250, 26, 0)
	createChild("BUTTON", "نسخ IP", bsPushButton|wsTabStop, 286, 84, 110, 32, idCopyIpBtn)
	createChild("STATIC", "منفذ التحكم: 8765   |   البث المباشر: 8767", 0, 24, 124, 380, 24, 0)

	createChild("STATIC", "رمز PIN:", 0, 24, 166, 80, 26, 0)
	hwndPinEdit = createChild("EDIT", initialPin, wsBorder|wsTabStop|esCenter, 110, 162, 110, 30, idPinEdit)
	createChild("BUTTON", "حفظ PIN", bsPushButton|wsTabStop, 232, 160, 164, 34, idSavePinBtn)

	createChild("BUTTON", "فتح منافذ جدار الحماية (Firewall)", bsPushButton|wsTabStop, 24, 214, 372, 38, idFwBtn)
	createChild("STATIC", "تأكد أن الهاتف والكمبيوتر على نفس شبكة Wi-Fi", 0, 24, 264, 380, 24, 0)

	procShowWindow.Call(hwnd, swShow)
	procUpdateWindow.Call(hwnd)

	var m msgStruct
	for {
		ret, _, _ := procGetMessageW.Call(uintptr(unsafe.Pointer(&m)), 0, 0, 0)
		if int32(ret) <= 0 {
			break
		}
		procTranslateMessage.Call(uintptr(unsafe.Pointer(&m)))
		procDispatchMessageW.Call(uintptr(unsafe.Pointer(&m)))
	}
}
