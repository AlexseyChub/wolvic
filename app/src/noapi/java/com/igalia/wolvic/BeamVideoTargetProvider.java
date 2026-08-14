/* -*- Mode: Java; c-basic-offset: 4; tab-width: 4; indent-tabs-mode: nil; -*-
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package com.igalia.wolvic;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

/** Transfers the Beam video Surface to Gecko's isolated media process. */
public final class BeamVideoTargetProvider extends ContentProvider {
    public static final String METHOD_GET_SURFACE = "getSurface";
    public static final String KEY_SURFACE = "surface";
    public static final String KEY_VIDEO_WIDTH = "videoWidth";
    public static final String KEY_VIDEO_HEIGHT = "videoHeight";
    private static volatile int sVideoWidth;
    private static volatile int sVideoHeight;

    public static int getVideoWidth() { return sVideoWidth; }
    public static int getVideoHeight() { return sVideoHeight; }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        final Bundle result = new Bundle();
        if (METHOD_GET_SURFACE.equals(method)) {
            if (extras != null) {
                sVideoWidth = extras.getInt(KEY_VIDEO_WIDTH, sVideoWidth);
                sVideoHeight = extras.getInt(KEY_VIDEO_HEIGHT, sVideoHeight);
            }
            if (sVideoWidth > 0 && sVideoHeight > 0) {
                VRBrowserActivity.notifyBeamVideoFrameReady(sVideoWidth, sVideoHeight);
            }
            final android.view.Surface surface = BeamVideoTarget.getSurface();
            result.putParcelable(KEY_SURFACE, surface);
        }
        return result;
    }

    @Override public Cursor query(Uri uri, String[] projection, String selection,
                                  String[] selectionArgs, String sortOrder) { return null; }
    @Override public String getType(Uri uri) { return null; }
    @Override public Uri insert(Uri uri, ContentValues values) { return null; }
    @Override public int delete(Uri uri, String selection, String[] selectionArgs) { return 0; }
    @Override public int update(Uri uri, ContentValues values, String selection,
                                String[] selectionArgs) { return 0; }
}
