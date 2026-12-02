// SPDX-License-Identifier: Apache-2.0
#pragma once

#include <pthread.h>

namespace hypertweak::native {

// Releases a mutex the caller already holds (taken with lock or trylock) at scope exit.
struct MutexUnlock {
    pthread_mutex_t* mutex;
    ~MutexUnlock() { pthread_mutex_unlock(mutex); }
};

}  // namespace hypertweak::native
