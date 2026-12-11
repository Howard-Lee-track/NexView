#include "screen_capturer_factory.h"

#include "screen_capturer_linux.h"

namespace nexview {

ScreenCapturer* ScreenCapturerFactory::Create() {
  return new ScreenCapturerLinux();
}

}  // namespace nexview
