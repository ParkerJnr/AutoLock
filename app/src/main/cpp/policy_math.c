#include "policy_math.h"

/* Pure policy function: no Android calls, allocations, or mutable global state. */
int autolock_is_locked(int64_t limit_millis, int64_t used_millis) {
    if (limit_millis <= 0) return 1;
    if (used_millis < 0) used_millis = 0;
    return used_millis >= limit_millis;
}
