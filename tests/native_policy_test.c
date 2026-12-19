#include <assert.h>
#include <stdio.h>
#include "policy_math.h"

int main(void) {
    assert(autolock_is_locked(0, 0) == 1);
    assert(autolock_is_locked(-1, 0) == 1);
    assert(autolock_is_locked(60000, -1) == 0);
    assert(autolock_is_locked(60000, 0) == 0);
    assert(autolock_is_locked(60000, 59999) == 0);
    assert(autolock_is_locked(60000, 60000) == 1);
    assert(autolock_is_locked(60000, 60001) == 1);
    puts("AutoLock native policy tests passed.");
    return 0;
}
