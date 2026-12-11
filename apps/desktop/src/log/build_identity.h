#ifndef _BUILD_IDENTITY_H_
#define _BUILD_IDENTITY_H_

namespace nexview {

struct BuildIdentity {
  const char* nexview_revision;
  const char* nexview_state;
  const char* minirtc_revision;
  const char* minirtc_state;
};

// Immutable build metadata; unavailable source metadata is reported as unknown.
const BuildIdentity& GetBuildIdentity();

}  // namespace nexview

#endif
