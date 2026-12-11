#ifndef _CONTROLLER_PROTOCOL_H_
#define _CONTROLLER_PROTOCOL_H_

#include "../../../libs/controller/include/mobile_controller_protocol.h"
#include "../../../libs/wire/include/preview_subscription.h"
namespace nexview::android_controller {
using mobile_controller::SecureAttentionMessage;
using mobile_controller::PrivacyMessage;
using mobile_controller::VideoSettingsMessage;
using mobile_controller::NetworkReport;
using mobile_controller::RelativeMouseMessage;

inline std::string VideoBitrateSettingsMessage(int quality, int rate, int preference,
                                               int max_bitrate_bps, bool audio,
                                               uint32_t request_id) {
  VideoSettings settings{quality, rate, preference, request_id, false};
  if (!ValidVideoSettings(settings) || request_id == 0 ||
      max_bitrate_bps < 0 || max_bitrate_bps > 30'000'000)
    return {};
  auto demand = PreviewSubscription::Interactive(quality, rate, preference, audio);
  demand.request_id = request_id;
  demand.max_bitrate_bps = max_bitrate_bps;
  return demand.ToJson().dump();
}
}

#endif
