#ifndef _SCREEN_CAPTURER_FACTORY_H_
#define _SCREEN_CAPTURER_FACTORY_H_

#include "screen_capturer.h"

namespace nexview {

class ScreenCapturerFactory {
 public:
  virtual ~ScreenCapturerFactory() {}

 public:
  ScreenCapturer* Create();
};
}  // namespace nexview
#endif
