#ifndef _CAPTURE_BACKEND_POLICY_H_
#define _CAPTURE_BACKEND_POLICY_H_

#include <array>

#include "screen_capture_method.h"

namespace nexview {

inline constexpr std::array<ScreenCaptureMethod, 3> WindowsCaptureBackendOrder() {
  // One policy for physical/virtual outputs, headless and secure desktops.
  return {ScreenCaptureMethod::Dxgi, ScreenCaptureMethod::Wgc,
          ScreenCaptureMethod::Gdi};
}

}  // namespace nexview

#endif
