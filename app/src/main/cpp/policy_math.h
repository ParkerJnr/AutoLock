#ifndef AUTOLOCK_POLICY_MATH_H
#define AUTOLOCK_POLICY_MATH_H

#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

int autolock_is_locked(int64_t limit_millis, int64_t used_millis);

#ifdef __cplusplus
}
#endif

#endif
