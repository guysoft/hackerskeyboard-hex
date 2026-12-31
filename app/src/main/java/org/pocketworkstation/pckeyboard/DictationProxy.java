/*
 * Copyright (C) 2026
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */

package org.pocketworkstation.pckeyboard;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * Bridges the keyboard's voice key to a locally installed dictation app.
 *
 * The bundled voiceimeutils can only hand off to Google's voice IME: the service
 * it uses to start a recognition activity is not declared in this app, and the
 * keyboard never registers for its results. This activity does the hand-off
 * directly - it is an Activity, so startActivityForResult is allowed - and gives
 * the dictation app's text back to the keyboard, which commits it to the field.
 *
 * The dictation app is found by package prefix, so both Hex builds work:
 * ly.anoma.hex (store) and ly.anoma.hex.preview (preview APK).
 */
public class DictationProxy extends Activity {
    private static final String TAG = "PCKeyboardDictation";

    /** Local dictation providers answer RecognizerIntent.ACTION_RECOGNIZE_SPEECH. */
    private static final String DICTATION_PACKAGE_PREFIX = "ly.anoma.hex";

    private static final int REQUEST_CODE_DICTATION = 0x4845;

    /**
     * Returns the installed dictation activity, or null when none is installed.
     */
    static ComponentName findDictationActivity(Context context) {
        Intent probe = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        probe.addCategory(Intent.CATEGORY_DEFAULT);
        List<ResolveInfo> candidates;
        try {
            candidates = context.getPackageManager().queryIntentActivities(probe, 0);
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not query dictation activities", e);
            return null;
        }
        for (ResolveInfo info : candidates) {
            if (info.activityInfo == null) {
                continue;
            }
            String packageName = info.activityInfo.packageName;
            if (packageName != null && packageName.startsWith(DICTATION_PACKAGE_PREFIX)) {
                return new ComponentName(packageName, info.activityInfo.name);
            }
        }
        return null;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        // A recreated proxy already has a recognition activity in front of it.
        if (savedInstanceState != null || isFinishing()) {
            return;
        }
        // Debug hook (this activity is not exported): lets the commit path be exercised
        // without a microphone, e.g.
        //   adb shell am start -n org.pocketworkstation.pckeyboard/.DictationProxy \
        //       --es debug_text "hello"
        if (getIntent() != null && getIntent().getBooleanExtra("debug_google", false)) {
            Log.i(TAG, "debug google");
            LatinIME.requestGoogleDictation();
            finish();
            return;
        }
        String debugText = getIntent() == null ? null
                : getIntent().getStringExtra("debug_text");
        if (debugText != null) {
            Log.i(TAG, "debug text: " + debugText);
            LatinIME.deliverDictation(debugText);
            finish();
            return;
        }
        ComponentName target = findDictationActivity(this);
        if (target == null) {
            finish();
            return;
        }
        Intent intent = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
        intent.setComponent(target);
        intent.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        try {
            startActivityForResult(intent, REQUEST_CODE_DICTATION);
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not start dictation activity "
                    + target.flattenToShortString(), e);
            finish();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        if (requestCode == REQUEST_CODE_DICTATION) {
            Log.i(TAG, "dictation returned: resultCode=" + resultCode + " data=" + data);
            if (resultCode == RESULT_OK && data != null) {
                ArrayList<String> results = data.getStringArrayListExtra(
                        RecognizerIntent.EXTRA_RESULTS);
                if (results != null && !results.isEmpty()) {
                    Log.i(TAG, "dictation text: " + results.get(0));
                    LatinIME.deliverDictation(results.get(0));
                } else {
                    Log.w(TAG, "dictation returned no EXTRA_RESULTS");
                }
            }
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        super.onActivityResult(requestCode, resultCode, data);
    }
}
