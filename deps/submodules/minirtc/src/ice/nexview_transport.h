#ifndef MINIRTC_NEXVIEW_TRANSPORT_H
#define MINIRTC_NEXVIEW_TRANSPORT_H

#include <cstddef>
#include <cstdint>
#include <cstring>

#include <openssl/ssl.h>

#include "ice_utils.h"

namespace minirtc {

inline constexpr char kNexViewTransportAttribute[] = "a=x-nexview-transport:1";
inline constexpr char kNexViewSrtpProfile[] = "SRTP_AEAD_AES_256_GCM";
inline constexpr unsigned char kNexViewAlpn[] = {
    9, 'n', 'e', 'x', 'v', 'i', 'e', 'w', '/', '1'};
inline constexpr size_t kNexViewSrtcpTrailer = 20;

inline bool SupportsNexViewTransport(const std::string& sdp) {
  return SupportsUniqueIceAttribute(sdp, "a=x-nexview-transport:",
                                    kNexViewTransportAttribute) &&
         !HasIceAttribute(sdp, "a=x-nexview-transport");
}

inline bool IsNexViewRtcp(const char* data, size_t size) noexcept {
  if (!data || size < 4 || (static_cast<uint8_t>(data[0]) >> 6) != 2) {
    return false;
  }
  const auto type = static_cast<uint8_t>(data[1]);
  // The native transport uses RTCP types 200–207. H.264 padding uses RTP
  // payload type 95, whose marker bit would otherwise collide with type 223.
  return type >= 200 && type <= 207;
}

inline int SelectNexViewAlpn(SSL*, const unsigned char** result,
                             unsigned char* length,
                             const unsigned char* offered,
                             unsigned int offered_length, void*) {
  unsigned char* selected = nullptr;
  if (SSL_select_next_proto(&selected, length, kNexViewAlpn,
                            sizeof(kNexViewAlpn), offered, offered_length) !=
      OPENSSL_NPN_NEGOTIATED) {
    return SSL_TLSEXT_ERR_ALERT_FATAL;
  }
  *result = selected;
  return SSL_TLSEXT_ERR_OK;
}

inline bool ConfigureNexViewDtlsContext(SSL_CTX* context) {
  SSL_CTX_set_alpn_select_cb(context, SelectNexViewAlpn, nullptr);
  return SSL_CTX_set_min_proto_version(context, DTLS1_2_VERSION) &&
         SSL_CTX_set_tlsext_use_srtp(context, kNexViewSrtpProfile) == 0;
}

inline bool NegotiatedNexViewTransport(SSL* ssl) {
  const unsigned char* protocol = nullptr;
  unsigned int protocol_length = 0;
  SSL_get0_alpn_selected(ssl, &protocol, &protocol_length);
  const auto* profile = SSL_get_selected_srtp_profile(ssl);
  return protocol && protocol_length == kNexViewAlpn[0] &&
         std::memcmp(protocol, kNexViewAlpn + 1, protocol_length) == 0 &&
         profile && std::strcmp(profile->name, kNexViewSrtpProfile) == 0;
}

}  // namespace minirtc

#endif
