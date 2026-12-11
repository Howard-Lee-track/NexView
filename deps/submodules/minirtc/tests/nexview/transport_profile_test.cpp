#ifdef NDEBUG
#undef NDEBUG
#endif

#include <algorithm>
#include <array>
#include <cassert>
#include <cstdint>
#include <memory>
#include <string>

#include "nexview_transport.h"
#include "srtp_engine.h"

using namespace minirtc;

namespace {

enum class ClientMode { NexView, OldSrtp, NoAlpn, WrongAlpn };

void CheckDtls(ClientMode mode) {
  using Context = std::unique_ptr<SSL_CTX, decltype(&SSL_CTX_free)>;
  using Connection = std::unique_ptr<SSL, decltype(&SSL_free)>;
  Context server_context(SSL_CTX_new(DTLS_method()), SSL_CTX_free);
  Context client_context(SSL_CTX_new(DTLS_method()), SSL_CTX_free);
  assert(server_context && client_context);
  assert(ConfigureNexViewDtlsContext(server_context.get()));
  assert(ConfigureNexViewDtlsContext(client_context.get()));
  std::unique_ptr<EVP_PKEY, decltype(&EVP_PKEY_free)> key(
      EVP_PKEY_Q_keygen(nullptr, nullptr, "EC", "prime256v1"), EVP_PKEY_free);
  std::unique_ptr<X509, decltype(&X509_free)> cert(X509_new(), X509_free);
  assert(key && cert);
  assert(X509_set_version(cert.get(), 2) == 1);
  assert(ASN1_INTEGER_set(X509_get_serialNumber(cert.get()), 1) == 1);
  assert(X509_gmtime_adj(X509_getm_notBefore(cert.get()), -60));
  assert(X509_gmtime_adj(X509_getm_notAfter(cert.get()), 60));
  assert(X509_set_pubkey(cert.get(), key.get()) == 1);
  auto* name = X509_get_subject_name(cert.get());
  assert(X509_NAME_add_entry_by_txt(name, "CN", MBSTRING_ASC,
      reinterpret_cast<const unsigned char*>("NexView test"), -1, -1, 0) == 1);
  assert(X509_set_issuer_name(cert.get(), name) == 1);
  assert(X509_sign(cert.get(), key.get(), EVP_sha256()) > 0);
  assert(SSL_CTX_use_certificate(server_context.get(), cert.get()) == 1);
  assert(SSL_CTX_use_PrivateKey(server_context.get(), key.get()) == 1);

  Connection server(SSL_new(server_context.get()), SSL_free);
  Connection client(SSL_new(client_context.get()), SSL_free);
  assert(server && client);
  if (mode == ClientMode::OldSrtp) {
    assert(SSL_set_tlsext_use_srtp(client.get(), "SRTP_AEAD_AES_128_GCM") == 0);
  }
  if (mode == ClientMode::WrongAlpn) {
    constexpr unsigned char wrong[] = {3, 'o', 'l', 'd'};
    assert(SSL_set_alpn_protos(client.get(), wrong, sizeof(wrong)) == 0);
  } else if (mode != ClientMode::NoAlpn) {
    assert(SSL_set_alpn_protos(client.get(), kNexViewAlpn, sizeof(kNexViewAlpn)) == 0);
  }
  BIO *client_bio = nullptr, *server_bio = nullptr;
  assert(BIO_new_bio_dgram_pair(&client_bio, 4096, &server_bio, 4096) == 1);
  SSL_set_bio(client.get(), client_bio, client_bio);
  SSL_set_bio(server.get(), server_bio, server_bio);
  SSL_set_connect_state(client.get());
  SSL_set_accept_state(server.get());
  for (int pass = 0; pass < 20; ++pass) {
    for (auto* endpoint : {client.get(), server.get()}) {
      if (SSL_is_init_finished(endpoint)) continue;
      const int result = SSL_do_handshake(endpoint);
      if (result == 1) continue;
      const int error = SSL_get_error(endpoint, result);
      if (error == SSL_ERROR_WANT_READ || error == SSL_ERROR_WANT_WRITE) continue;
      assert(mode != ClientMode::NexView);
      return;
    }
    if (SSL_is_init_finished(client.get()) && SSL_is_init_finished(server.get())) {
      assert(NegotiatedNexViewTransport(client.get()) == (mode == ClientMode::NexView));
      assert(NegotiatedNexViewTransport(server.get()) == (mode == ClientMode::NexView));
      return;
    }
  }
  assert(false && "DTLS pair did not reach a terminal state");
}

}  // namespace

int main() {
  const std::string capability = std::string(kNexViewTransportAttribute) + "\r\n";
  assert(SupportsNexViewTransport("v=0\r\n" + capability));
  assert(!SupportsNexViewTransport("v=0\r\n"));
  assert(!SupportsNexViewTransport(capability + capability));
  assert(!SupportsNexViewTransport(capability + "a=x-nexview-transport:2\r\n"));
  assert(!SupportsNexViewTransport(capability + "a=x-nexview-transport\r\n"));
  CheckDtls(ClientMode::NexView);
  CheckDtls(ClientMode::OldSrtp);
  CheckDtls(ClientMode::NoAlpn);
  CheckDtls(ClientMode::WrongAlpn);

  SrtpEngine::Params params;
  for (size_t i = 0; i < sizeof(params.key); ++i) {
    params.key[i] = static_cast<uint8_t>(i + 1);
  }
  for (size_t i = 0; i < sizeof(params.salt); ++i) {
    params.salt[i] = static_cast<uint8_t>(i + 101);
  }
  static_assert(sizeof(params.key) == 32);
  params.ssrc = 123;

  auto rtp_sender = SrtpEngine::CreateSender(params);
  auto rtp_receiver = SrtpEngine::CreateReceiver(params);
  assert(rtp_sender.valid() && rtp_receiver.valid());
  const std::array<uint8_t, 16> rtp{
      0x80, 0x60, 0, 1, 0, 0, 0, 2, 0, 0, 0, 123, 1, 2, 3, 4};
  std::array<uint8_t, 128> buffer{};
  std::copy(rtp.begin(), rtp.end(), buffer.begin());
  int length = static_cast<int>(rtp.size());
  assert(rtp_sender.protectRtp(buffer.data(), &length) == 0);
  assert(length == static_cast<int>(rtp.size()) + 16);
  auto rtp_replay = buffer;
  int rtp_replay_size = length;
  assert(rtp_receiver.unprotectRtp(buffer.data(), &length) == 0);
  assert(std::equal(rtp.begin(), rtp.end(), buffer.begin()));
  assert(rtp_receiver.unprotectRtp(rtp_replay.data(), &rtp_replay_size) < 0);

  auto control_sender = SrtpEngine::CreateControlSender(params);
  auto control_receiver = SrtpEngine::CreateControlReceiver(params);
  assert(control_sender.valid() && control_receiver.valid());
  const std::array<uint8_t, 12> rtcp{0x80, 204, 0, 2, 0, 0, 0, 123, 'T', 'E', 'S', 'T'};
  assert(IsNexViewRtcp(reinterpret_cast<const char*>(rtcp.data()), rtcp.size()));
  assert(!IsNexViewRtcp(reinterpret_cast<const char*>(rtp.data()), rtp.size()));
  constexpr char marked_padding[]{static_cast<char>(0x80), static_cast<char>(223), 0, 0};
  assert(!IsNexViewRtcp(marked_padding, sizeof(marked_padding)));
  std::copy(rtcp.begin(), rtcp.end(), buffer.begin());
  length = static_cast<int>(rtcp.size());
  auto plaintext = buffer;
  int plaintext_size = length;
  assert(control_receiver.unprotectRtcp(plaintext.data(), &plaintext_size) < 0);
  assert(control_sender.protectRtcp(buffer.data(), &length) == 0);
  assert(length == static_cast<int>(rtcp.size()) + 20);
  auto altered = buffer;
  altered[8] ^= 1;
  int altered_size = length;
  assert(control_receiver.unprotectRtcp(altered.data(), &altered_size) < 0);
  auto replay = buffer;
  int replay_size = length;
  assert(control_receiver.unprotectRtcp(buffer.data(), &length) == 0);
  assert(std::equal(rtcp.begin(), rtcp.end(), buffer.begin()));
  assert(control_receiver.unprotectRtcp(replay.data(), &replay_size) < 0);
}
