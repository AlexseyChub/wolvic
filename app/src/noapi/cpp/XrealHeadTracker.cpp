/* -*- Mode: C++; tab-width: 20; indent-tabs-mode: nil; c-basic-offset: 2 -*-
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

#include "XrealHeadTracker.h"

#include <dlfcn.h>
#include <time.h>

#include <cmath>
#include <cstdint>
#include <mutex>

namespace crow {

namespace {

// XREAL's XrSystem maps TRACKING_MODE_3DOF (2) to NR perception type 1.
// Type 0 is the default/6DoF path and aborts on Beam, whose glasses
// configuration reports no RGB or gray tracking cameras.
constexpr int32_t kHeadTrackingPerceptionType = 1;

template <typename T>
bool
LoadSymbol(void* aLibrary, const char* aName, T& aFunction) {
  dlerror();
  aFunction = reinterpret_cast<T>(dlsym(aLibrary, aName));
  const char* error = dlerror();
  if (!aFunction || error) {
    aFunction = nullptr;
    return false;
  }
  return true;
}

uint64_t
MonotonicTimeNanoseconds() {
  timespec now{};
  if (clock_gettime(CLOCK_MONOTONIC, &now) != 0) {
    return 0;
  }
  return static_cast<uint64_t>(now.tv_sec) * 1000000000ULL +
         static_cast<uint64_t>(now.tv_nsec);
}

} // namespace

struct XrealHeadTracker::State {
  using Result = int32_t;
  using APICreate = Result (*)(jobject, uint64_t*);
  using APIAction = Result (*)(uint64_t);
  using APISetNetworkType = Result (*)(uint64_t, int32_t);
  using PerceptionGroupCreate = Result (*)(uint64_t*);
  using PerceptionGroupGetCount = Result (*)(uint64_t, int32_t*);
  using PerceptionGroupCheckType = int32_t (*)(uint64_t, int32_t, int32_t);
  using PerceptionGroupGetId = Result (*)(uint64_t, int32_t, int32_t*);
  using PerceptionGroupDestroy = Result (*)(uint64_t);
  using PerceptionCreate = Result (*)(int32_t, uint64_t*);
  using PerceptionAction = Result (*)(uint64_t);
  using HeadTrackingCreate = Result (*)(uint64_t, uint64_t*);
  using HeadTrackingDestroy = Result (*)(uint64_t, uint64_t);
  using HeadTrackingAcquirePose = Result (*)(uint64_t, uint64_t, uint64_t, uint64_t*);
  using HeadPoseGetReason = Result (*)(uint64_t, uint64_t, int32_t*);
  using HeadPoseGetPose = Result (*)(uint64_t, uint64_t, float*);
  using HeadPoseDestroy = Result (*)(uint64_t, uint64_t);

  void* library = nullptr;
  uint64_t api = 0;
  uint64_t perception = 0;
  uint64_t headTracking = 0;
  bool apiStarted = false;
  bool perceptionStarted = false;
  bool ready = false;
  bool paused = false;
  std::mutex mutex;

  APICreate apiCreate = nullptr;
  APIAction apiStart = nullptr;
  APIAction apiStop = nullptr;
  APIAction apiDestroy = nullptr;
  APISetNetworkType apiSetNetworkType = nullptr;
  PerceptionGroupCreate groupCreate = nullptr;
  PerceptionGroupGetCount groupGetCount = nullptr;
  PerceptionGroupCheckType groupCheckType = nullptr;
  PerceptionGroupGetId groupGetId = nullptr;
  PerceptionGroupDestroy groupDestroy = nullptr;
  PerceptionCreate perceptionCreate = nullptr;
  PerceptionAction perceptionStart = nullptr;
  PerceptionAction perceptionPause = nullptr;
  PerceptionAction perceptionResume = nullptr;
  PerceptionAction perceptionStop = nullptr;
  PerceptionAction perceptionDestroy = nullptr;
  HeadTrackingCreate headCreate = nullptr;
  HeadTrackingDestroy headDestroy = nullptr;
  HeadTrackingAcquirePose acquirePose = nullptr;
  HeadPoseGetReason getTrackingReason = nullptr;
  HeadPoseGetPose getPose = nullptr;
  HeadPoseDestroy poseDestroy = nullptr;

  bool LoadFunctions() {
    return LoadSymbol(library, "NRAPICreate", apiCreate) &&
           LoadSymbol(library, "NRAPIStart", apiStart) &&
           LoadSymbol(library, "NRAPIStop", apiStop) &&
           LoadSymbol(library, "NRAPIDestroy", apiDestroy) &&
           LoadSymbol(library, "NRAPIInitSetNetworkType", apiSetNetworkType) &&
           LoadSymbol(library, "NRPerceptionGroupCreate", groupCreate) &&
           LoadSymbol(library, "NRPerceptionGroupGetCount", groupGetCount) &&
           LoadSymbol(library, "NRPerceptionGroupCheckPerceptionType", groupCheckType) &&
           LoadSymbol(library, "NRPerceptionGroupGetPerceptionId", groupGetId) &&
           LoadSymbol(library, "NRPerceptionGroupDestroy", groupDestroy) &&
           LoadSymbol(library, "NRPerceptionCreate", perceptionCreate) &&
           LoadSymbol(library, "NRPerceptionStart", perceptionStart) &&
           LoadSymbol(library, "NRPerceptionPause", perceptionPause) &&
           LoadSymbol(library, "NRPerceptionResume", perceptionResume) &&
           LoadSymbol(library, "NRPerceptionStop", perceptionStop) &&
           LoadSymbol(library, "NRPerceptionDestroy", perceptionDestroy) &&
           LoadSymbol(library, "NRHeadTrackingCreate", headCreate) &&
           LoadSymbol(library, "NRHeadTrackingDestroy", headDestroy) &&
           LoadSymbol(library, "NRHeadTrackingAcquireHeadPose", acquirePose) &&
           LoadSymbol(library, "NRHeadPoseGetTrackingReason", getTrackingReason) &&
           LoadSymbol(library, "NRHeadPoseGetPose", getPose) &&
           LoadSymbol(library, "NRHeadPoseDestroy", poseDestroy);
  }

  void ShutdownLocked() {
    ready = false;
    paused = false;

    if (headTracking && perception && headDestroy) {
      headDestroy(perception, headTracking);
    }
    headTracking = 0;

    if (perceptionStarted && perception && perceptionStop) {
      perceptionStop(perception);
    }
    perceptionStarted = false;

    if (perception && perceptionDestroy) {
      perceptionDestroy(perception);
    }
    perception = 0;

    if (apiStarted && api && apiStop) {
      apiStop(api);
    }
    apiStarted = false;

    if (api && apiDestroy) {
      apiDestroy(api);
    }
    api = 0;

    if (library) {
      dlclose(library);
      library = nullptr;
    }
  }
};

XrealHeadTracker::XrealHeadTracker()
    : m(std::make_unique<State>()) {
}

XrealHeadTracker::~XrealHeadTracker() {
  Shutdown();
}

bool
XrealHeadTracker::Initialize(JNIEnv*, jobject aActivity) {
  std::lock_guard<std::mutex> lock(m->mutex);
  m->ShutdownLocked();

  m->library = dlopen("libnr_api.so", RTLD_NOW | RTLD_LOCAL);
  if (!m->library) {
    return false;
  }
  if (!m->LoadFunctions()) {
    m->ShutdownLocked();
    return false;
  }

  State::Result result = m->apiCreate(aActivity, &m->api);
  if (result != 0 || !m->api) {
    m->ShutdownLocked();
    return false;
  }

  result = m->apiStart(m->api);
  if (result != 0) {
    m->ShutdownLocked();
    return false;
  }
  m->apiStarted = true;

  // This is the same initialization order used by XREAL's own native wrapper.
  result = m->apiSetNetworkType(m->api, 0);

  uint64_t group = 0;
  result = m->groupCreate(&group);
  if (result != 0 || !group) {
    m->ShutdownLocked();
    return false;
  }

  int32_t count = 0;
  result = m->groupGetCount(group, &count);
  if (result != 0) {
    m->groupDestroy(group);
    m->ShutdownLocked();
    return false;
  }

  int32_t perceptionId = -1;
  for (int32_t index = 0; index < count; ++index) {
    const int32_t isThreeDof =
        m->groupCheckType(group, index, kHeadTrackingPerceptionType);
    if (isThreeDof) {
      result = m->groupGetId(group, index, &perceptionId);
      if (result == 0) {
        break;
      }
      perceptionId = -1;
    }
  }
  m->groupDestroy(group);
  if (perceptionId < 0) {
    m->ShutdownLocked();
    return false;
  }

  result = m->perceptionCreate(perceptionId, &m->perception);
  if (result != 0 || !m->perception) {
    m->ShutdownLocked();
    return false;
  }

  result = m->perceptionStart(m->perception);
  if (result != 0) {
    m->ShutdownLocked();
    return false;
  }
  m->perceptionStarted = true;

  result = m->headCreate(m->perception, &m->headTracking);
  if (result != 0 || !m->headTracking) {
    m->ShutdownLocked();
    return false;
  }

  m->ready = true;
  return true;
}

void
XrealHeadTracker::Shutdown() {
  std::lock_guard<std::mutex> lock(m->mutex);
  m->ShutdownLocked();
}

void
XrealHeadTracker::Pause() {
  std::lock_guard<std::mutex> lock(m->mutex);
  if (!m->ready || m->paused) {
    return;
  }
  const State::Result result = m->perceptionPause(m->perception);
  if (result == 0) {
    m->paused = true;
  }
}

void
XrealHeadTracker::Resume() {
  std::lock_guard<std::mutex> lock(m->mutex);
  if (!m->ready || !m->paused) {
    return;
  }
  const State::Result result = m->perceptionResume(m->perception);
  if (result == 0) {
    m->paused = false;
  }
}

bool
XrealHeadTracker::GetPose(vrb::Matrix& aPose) {
  std::lock_guard<std::mutex> lock(m->mutex);
  if (!m->ready || m->paused) {
    return false;
  }

  uint64_t pose = 0;
  State::Result result = m->acquirePose(m->perception, m->headTracking,
                                        MonotonicTimeNanoseconds(), &pose);
  if (result != 0 || !pose) {
    return false;
  }

  float matrix[16] = {
      1.0f, 0.0f, 0.0f, 0.0f,
      0.0f, 1.0f, 0.0f, 0.0f,
      0.0f, 0.0f, 1.0f, 0.0f,
      0.0f, 0.0f, 0.0f, 1.0f
  };
  result = m->getPose(m->perception, pose, matrix);
  m->poseDestroy(m->perception, pose);
  if (result != 0) {
    return false;
  }

  for (float value : matrix) {
    if (!std::isfinite(value)) {
      return false;
    }
  }

  // NoAPI is intentionally 3DoF here: retain only orientation and keep the
  // existing safe browser/immersive translation managed by DeviceDelegateNoAPI.
  matrix[3] = 0.0f;
  matrix[7] = 0.0f;
  matrix[11] = 0.0f;
  matrix[12] = 0.0f;
  matrix[13] = 0.0f;
  matrix[14] = 0.0f;
  matrix[15] = 1.0f;
  aPose = vrb::Matrix::FromColumnMajor(matrix);
  return true;
}

} // namespace crow
