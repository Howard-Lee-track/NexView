#ifndef _DEVICE_CONTROLLER_FACTORY_H_
#define _DEVICE_CONTROLLER_FACTORY_H_

#include "device_controller.h"

namespace nexview {

class DeviceControllerFactory {
 public:
  enum Device { Mouse = 0, Keyboard };

 public:
  virtual ~DeviceControllerFactory() {}

 public:
  DeviceController* Create(Device device);
};
}  // namespace nexview
#endif
