#include "runtime/trusted_devices.h"
#include "private_file.h"

#include <algorithm>
#ifdef NDEBUG
#undef NDEBUG
#endif
#include <cassert>
#include <filesystem>

int main(int argc, char** argv) {
  using nexview::TrustedDevices;
  assert(argc == 2);
  const std::filesystem::path root(argv[1]);
  const TrustedDevices controller(root / "controller", root / "controller-cache");
  const TrustedDevices other(root / "other", root / "other-cache");
  const auto nonce = TrustedDevices::Nonce();
  const auto proof = controller.Prove(nonce, "123456789", "Tablet");
  const auto verified = TrustedDevices::Verify(proof, nonce);
  assert(verified && verified->fingerprint == controller.Fingerprint());
  const auto second = TrustedDevices::Verify(
      other.Prove(nonce, "123456789", "Another tablet"), nonce);
  assert(second && second->fingerprint != verified->fingerprint);

  auto grouped = controller.Fingerprint();
  std::transform(grouped.begin(), grouped.end(), grouped.begin(),
                 [](char c) { return c >= 'a' && c <= 'f' ? c - 'a' + 'A' : c; });
  grouped.insert(4, " ");
  const auto pairing = TrustedDevices::FingerprintDevice("123 456 789", grouped);
  assert(pairing && pairing->device_id == "123456789" && pairing->public_key.empty());
  assert(!TrustedDevices::FingerprintDevice("123456789", "bad fingerprint"));
  assert(!TrustedDevices::FingerprintDevice(" ", grouped));
  const auto host_path = root / "host";
  {
    TrustedDevices host(host_path, root / "host-cache");
    assert(!host.Contains(verified->fingerprint));
    assert(!host.RememberVerifiedKey(*verified));
    host.Add(*pairing);
    assert(host.Contains(verified->fingerprint));
    assert(!host.Contains(second->fingerprint));
    host.Add(*second);
  }
  {
    TrustedDevices host(host_path, root / "host-cache", true);
    assert(host.Contains(verified->fingerprint));
    assert(host.Contains(second->fingerprint));
    assert(host.RememberVerifiedKey(*verified));
    assert(!host.RememberVerifiedKey(*verified));
    assert(host.List().size() == 2);
    const auto saved = nlohmann::json::parse(nexview::private_file::Read(host_path / "devices.json"));
    assert(!saved.contains("fingerprints"));
    assert(std::any_of(saved.at("devices").begin(), saved.at("devices").end(),
                       [&](const auto& row) { return row.at("public_key") == verified->public_key; }));
    host.Remove(verified->fingerprint);
    assert(!host.RememberVerifiedKey(*verified));
    assert(!host.Contains(verified->fingerprint));
    assert(host.Contains(second->fingerprint));
  }
  {
    TrustedDevices host(host_path, root / "host-cache", true);
    host.Replace({*pairing, *second});
    assert(host.Contains(verified->fingerprint));
    assert(host.Contains(second->fingerprint));
  }
}
