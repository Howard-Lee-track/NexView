#ifndef _SCREEN_CAPTURE_METHOD_H_
#define _SCREEN_CAPTURE_METHOD_H_

namespace nexview {

// Backend identifiers. Auto starts the fixed DXGI/WGC/GDI selection order.
enum class ScreenCaptureMethod { Auto = 0, Dxgi = 1, Wgc = 2, Gdi = 3 };

}  // namespace nexview

#endif
