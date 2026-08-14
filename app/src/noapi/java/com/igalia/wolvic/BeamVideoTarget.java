/* -*- Mode: Java; c-basic-offset: 4; tab-width: 4; indent-tabs-mode: nil; -*-
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package com.igalia.wolvic;

import android.view.Surface;

/** Shares Wolvic's VR sphere producer Surface with the GeckoView video bridge. */
public final class BeamVideoTarget {
    private static volatile Surface sSurface;

    private BeamVideoTarget() {}

    public static void setSurface(final Surface surface) {
        sSurface = surface;
    }

    public static Surface getSurface() {
        return sSurface;
    }

    public static void clearSurface(final Surface surface) {
        if (sSurface == surface) {
            sSurface = null;
        }
    }
}
