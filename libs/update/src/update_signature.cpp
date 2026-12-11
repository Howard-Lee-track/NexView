#include "update_signature.h"

#include <openssl/evp.h>

#include <array>
#include <memory>

namespace nexview::updater {
namespace {
int Digit(char value) {
  if (value >= '0' && value <= '9') return value - '0';
  if (value >= 'a' && value <= 'f') return value - 'a' + 10;
  return -1;
}

template <std::size_t size>
std::array<unsigned char, size> Decode(std::string_view value) {
  std::array<unsigned char, size> bytes{};
  for (std::size_t i = 0; i < size; ++i)
    bytes[i] = static_cast<unsigned char>(Digit(value[2 * i]) * 16 + Digit(value[2 * i + 1]));
  return bytes;
}
}

bool IsLowerHex(std::string_view value, std::size_t length) {
  if (value.size() != length) return false;
  for (char byte : value) if (Digit(byte) < 0) return false;
  return true;
}

bool VerifySignature(std::string_view payload, std::string_view signature,
                     std::string_view public_key) {
  if (!IsLowerHex(signature, 128) || !IsLowerHex(public_key, 64)) return false;
  const auto sig_bytes = Decode<64>(signature);
  const auto key_bytes = Decode<32>(public_key);
  std::unique_ptr<EVP_PKEY, decltype(&EVP_PKEY_free)> key(
      EVP_PKEY_new_raw_public_key(EVP_PKEY_ED25519, nullptr, key_bytes.data(), key_bytes.size()),
      EVP_PKEY_free);
  std::unique_ptr<EVP_MD_CTX, decltype(&EVP_MD_CTX_free)> context(
      EVP_MD_CTX_new(), EVP_MD_CTX_free);
  return key && context &&
         EVP_DigestVerifyInit(context.get(), nullptr, nullptr, nullptr, key.get()) == 1 &&
         EVP_DigestVerify(context.get(), sig_bytes.data(), sig_bytes.size(),
                          reinterpret_cast<const unsigned char*>(payload.data()), payload.size()) == 1;
}
}
