#ifndef _SPEAKER_CAPTURER_FACTORY_H_
#define _SPEAKER_CAPTURER_FACTORY_H_

#include "speaker_capturer.h"

namespace nexview {

class SpeakerCapturerFactory {
 public:
  virtual ~SpeakerCapturerFactory() {}

 public:
  SpeakerCapturer* Create();
};
}  // namespace nexview
#endif
