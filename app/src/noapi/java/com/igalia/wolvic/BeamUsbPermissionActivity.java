/* -*- Mode: Java; c-basic-offset: 4; tab-width: 4; indent-tabs-mode: nil; -*-
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package com.igalia.wolvic;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Bundle;

import androidx.preference.PreferenceManager;

/**
 * Requests ordinary Android USB permission for the connected XREAL glasses.
 * This activity does not change display modes or start any XREAL display API.
 */
public final class BeamUsbPermissionActivity extends Activity {
    private static final String START_PAGE =
            "resource://android/assets/beam_start.html";
    private static final int XREAL_VENDOR_ID = 13080;
    private static final int XREAL_PRODUCT_ID = 1074;

    private boolean mReceiverRegistered;
    private boolean mBrowserLaunched;

    private String getPermissionAction() {
        return getPackageName() + ".XREAL_USB_PERMISSION";
    }

    private final BroadcastReceiver mPermissionReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (!getPermissionAction().equals(intent.getAction())) {
                return;
            }
            final boolean granted = intent.getBooleanExtra(
                    UsbManager.EXTRA_PERMISSION_GRANTED, false);
            // A denial keeps Wolvic usable with its fixed-view fallback.
            launchBrowser();
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Beam is memory constrained. Restoring a previously playing video here can make
        // Wolvic unresponsive before the user can interact with the browser.
        PreferenceManager.getDefaultSharedPreferences(this)
                .edit()
                .putBoolean(getString(R.string.settings_key_restore_tabs), false)
                .commit();

        registerReceiver(mPermissionReceiver, new IntentFilter(getPermissionAction()));
        mReceiverRegistered = true;

        final UsbManager manager = (UsbManager) getSystemService(USB_SERVICE);
        final UsbDevice glasses = findXrealGlasses(manager);
        if (glasses == null) {
            launchBrowser();
            return;
        }
        if (manager.hasPermission(glasses)) {
            launchBrowser();
            return;
        }

        final Intent permissionBroadcast =
                new Intent(getPermissionAction()).setPackage(getPackageName());
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            flags |= PendingIntent.FLAG_MUTABLE;
        }
        final PendingIntent permissionIntent = PendingIntent.getBroadcast(
                this, 0, permissionBroadcast, flags);
        manager.requestPermission(glasses, permissionIntent);
    }

    private UsbDevice findXrealGlasses(UsbManager manager) {
        for (UsbDevice device : manager.getDeviceList().values()) {
            if (device.getVendorId() == XREAL_VENDOR_ID &&
                    device.getProductId() == XREAL_PRODUCT_ID) {
                return device;
            }
        }
        return null;
    }

    private void launchBrowser() {
        if (mBrowserLaunched) {
            return;
        }
        mBrowserLaunched = true;
        startActivity(new Intent(this, VRBrowserActivity.class)
                .putExtra(VRBrowserActivity.EXTRA_URL, START_PAGE));
        finish();
    }

    @Override
    protected void onDestroy() {
        if (mReceiverRegistered) {
            try {
                unregisterReceiver(mPermissionReceiver);
            } catch (IllegalArgumentException ignored) {
            }
            mReceiverRegistered = false;
        }
        super.onDestroy();
    }
}
