#include "screen_capturer_factory.h"

#include "screen_capturer_win.h"

namespace nexview {

ScreenCapturer* ScreenCapturerFactory::Create() {
  return new ScreenCapturerWin();
}

}  // namespace nexview
