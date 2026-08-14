/* -*- Mode: C++; tab-width: 20; indent-tabs-mode: nil; c-basic-offset: 2 -*-
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

#ifndef XREAL_HEAD_TRACKER_DOT_H
#define XREAL_HEAD_TRACKER_DOT_H

#include "vrb/Matrix.h"

#include <jni.h>
#include <memory>

namespace crow {

// Uses only XREAL's perception/head-pose API. It deliberately does not touch
// NRDisplay, GlassesDisplay, OpenXR, Android display modes, or render surfaces.
class XrealHeadTracker {
public:
  XrealHeadTracker();
  ~XrealHeadTracker();

  bool Initialize(JNIEnv* aEnv, jobject aActivity);
  void Shutdown();
  void Pause();
  void Resume();
  bool GetPose(vrb::Matrix& aPose);

private:
  struct State;
  std::unique_ptr<State> m;
};

} // namespace crow

#endif // XREAL_HEAD_TRACKER_DOT_H
