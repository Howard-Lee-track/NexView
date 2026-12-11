#ifndef _HOST_ACCESS_H_
#define _HOST_ACCESS_H_

namespace nexview::harmony::desktop {
// Values come from AbilityKit's actual permission checks, never saved settings.
void SetHostPermissions(bool control_device, bool screen_recording);
}

#endif
