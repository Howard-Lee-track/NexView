#include "screen_capturer_factory.h"

#include "screen_capturer_sck.h"

namespace nexview {

ScreenCapturer* ScreenCapturerFactory::Create() {
  return new ScreenCapturerSck();
}

}  // namespace nexview
