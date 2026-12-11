#ifndef _SPEAKER_CAPTURER_H_
#define _SPEAKER_CAPTURER_H_

#include <functional>

namespace nexview {

class SpeakerCapturer {
 public:
  typedef std::function<void(unsigned char*, size_t, const char*)>
      speaker_data_cb;

 public:
  virtual ~SpeakerCapturer() {}

 public:
  virtual int Init(speaker_data_cb cb) = 0;
  virtual int Destroy() = 0;
  virtual int Start() = 0;
  virtual int Stop() = 0;
  // Called on the same control worker as Init/Start/Stop. Must not block.
  virtual bool IsRunning() const = 0;
};
}  // namespace nexview
#endif
