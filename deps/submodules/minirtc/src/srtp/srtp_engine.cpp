#include "srtp_engine.h"

#include <array>
#include <openssl/crypto.h>

#include "log.h"

namespace minirtc {

void SrtpEngine::GlobalInit() {
  // The libsrtp package serializes and reference-counts global initialization.
  // Keep one native reference for the process lifetime, independent of Web
  // connections acquiring and releasing their own reference.
  static const bool initialized = []() {
    const auto status = srtp_init();
    if (status != srtp_err_status_ok) {
      throw std::runtime_error(
          std::string("srtp_init failed: ") + ErrToStr(status));
    }
    return true;
  }();

  (void)initialized;
}

const char* SrtpEngine::ErrToStr(srtp_err_status_t e) {
  switch (e) {
    case srtp_err_status_ok:
      return "ok";
    case srtp_err_status_fail:
      return "fail";
    case srtp_err_status_bad_param:
      return "bad_param";
    case srtp_err_status_alloc_fail:
      return "alloc_fail";
    case srtp_err_status_dealloc_fail:
      return "dealloc_fail";
    case srtp_err_status_init_fail:
      return "init_fail";
    case srtp_err_status_terminus:
      return "terminus";
    case srtp_err_status_auth_fail:
      return "auth_fail";
    case srtp_err_status_cipher_fail:
      return "cipher_fail";
    case srtp_err_status_replay_fail:
      return "replay_fail";
    case srtp_err_status_replay_old:
      return "replay_old";
    case srtp_err_status_algo_fail:
      return "algo_fail";
    case srtp_err_status_no_such_op:
      return "no_such_op";
    case srtp_err_status_no_ctx:
      return "no_ctx";
    case srtp_err_status_cant_check:
      return "cant_check";
    case srtp_err_status_key_expired:
      return "key_expired";
    case srtp_err_status_socket_err:
      return "socket_err";
    case srtp_err_status_signal_err:
      return "signal_err";
    case srtp_err_status_nonce_bad:
      return "nonce_bad";
    case srtp_err_status_read_fail:
      return "read_fail";
    case srtp_err_status_write_fail:
      return "write_fail";
    case srtp_err_status_parse_err:
      return "parse_err";
    case srtp_err_status_encode_err:
      return "encode_err";
    case srtp_err_status_semaphore_err:
      return "semaphore_err";
    case srtp_err_status_pfkey_err:
      return "pfkey_err";
    case srtp_err_status_bad_mki:
      return "bad_mki";
    case srtp_err_status_pkt_idx_old:
      return "pkt_idx_old";
    case srtp_err_status_pkt_idx_adv:
      return "pkt_idx_adv";
    default:
      return "unknown";
  }
}

srtp_t SrtpEngine::CreateSessionInternal(const Params& p, srtp_ssrc_type_t type) {
  GlobalInit();

  std::array<uint8_t, sizeof(p.key) + sizeof(p.salt)> mk{};
  std::memcpy(mk.data(), p.key, sizeof(p.key));
  std::memcpy(mk.data() + sizeof(p.key), p.salt, sizeof(p.salt));
  srtp_policy_t pol{};
  srtp_crypto_policy_set_aes_gcm_256_16_auth(&pol.rtp);
  srtp_crypto_policy_set_aes_gcm_256_16_auth(&pol.rtcp);
  pol.ssrc.type = type;
  pol.ssrc.value = type == ssrc_specific ? p.ssrc : 0;
  pol.key = mk.data();
  pol.window_size = 1200; // Set the replay window size for SRTP packets
  pol.allow_repeat_tx = 0;
  pol.enc_xtn_hdr_count = 0;
  pol.next = nullptr;

  srtp_t SrtpSession = nullptr;
  srtp_err_status_t st = srtp_create(&SrtpSession, &pol);
  OPENSSL_cleanse(mk.data(), mk.size());
  if (st != srtp_err_status_ok) {
    LOG_ERROR("srtp_create failed: {}", ErrToStr(st));
    return nullptr;
  }

  return SrtpSession;
}

SrtpEngine::SrtpSession SrtpEngine::CreateSender(const Params& p) {
  if (p.ssrc == 0) {
    throw std::invalid_argument("sender requires a non-zero SSRC");
  }
  return SrtpSession{CreateSessionInternal(p, ssrc_specific)};
}

SrtpEngine::SrtpSession SrtpEngine::CreateReceiver(const Params& p) {
  return SrtpSession{CreateSessionInternal(
      p, p.receiver_any_inbound ? ssrc_any_inbound : ssrc_specific)};
}

SrtpEngine::SrtpSession SrtpEngine::CreateControlSender(const Params& p) {
  return SrtpSession{CreateSessionInternal(p, ssrc_any_outbound)};
}

SrtpEngine::SrtpSession SrtpEngine::CreateControlReceiver(const Params& p) {
  return SrtpSession{CreateSessionInternal(p, ssrc_any_inbound)};
}

int SrtpEngine::SrtpSession::protectRtp(uint8_t* buf, int* len) const {
  if (!session_) {
    return -static_cast<int>(srtp_err_status_no_ctx);
  }

  if (!buf || !len || *len <= 0) {
    return -static_cast<int>(srtp_err_status_bad_param);
  }

  // Caller must ensure tailroom >= 16 for GCM tag.
  return -static_cast<int>(srtp_protect(session_, buf, len));
}

int SrtpEngine::SrtpSession::unprotectRtp(uint8_t* buf, int* len) const {
  if (!session_) {
    return -static_cast<int>(srtp_err_status_no_ctx);
  }

  if (!buf || !len || *len <= 0) {
    return -static_cast<int>(srtp_err_status_bad_param);
  }

  return -static_cast<int>(srtp_unprotect(session_, buf, len));
}

int SrtpEngine::SrtpSession::protectRtcp(uint8_t* buf, int* len) const {
  if (!session_) return -static_cast<int>(srtp_err_status_no_ctx);
  if (!buf || !len || *len < 8) {
    return -static_cast<int>(srtp_err_status_bad_param);
  }
  return -static_cast<int>(srtp_protect_rtcp(session_, buf, len));
}

int SrtpEngine::SrtpSession::unprotectRtcp(uint8_t* buf, int* len) const {
  if (!session_) return -static_cast<int>(srtp_err_status_no_ctx);
  if (!buf || !len || *len < 28) {
    return -static_cast<int>(srtp_err_status_bad_param);
  }
  return -static_cast<int>(srtp_unprotect_rtcp(session_, buf, len));
}
}  // namespace minirtc
