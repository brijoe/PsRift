// SPDX-License-Identifier: AGPL-3.0-only
package io.github.brijoe.psrift.stream;
import android.content.Context;
import android.content.SharedPreferences;

/** Backward-compatible preferences: no writes or migration on load. */
public final class StreamSettingsStore {
    private StreamSettingsStore(){}
    public static StreamSettings load(Context context){
        SharedPreferences p=context.getSharedPreferences("psRiftPreferences",Context.MODE_PRIVATE);
        return new StreamSettings(p.getString("picture","BALANCED"),p.getInt("customHeight",1080),p.getInt("customFps",60),p.getBoolean("customBitrateAuto",true),p.getInt("customBitrateKbps",15000),p.getString("videoCodec","H264"),p.getString("displayMode","FIT"),p.getString("statsMode","SIMPLE"));
    }
    public static void customize(Context context,int height,int fps,boolean auto,int bitrate){
        context.getSharedPreferences("psRiftPreferences",Context.MODE_PRIVATE).edit().putString("picture","CUSTOM")
            .putInt("customHeight",StreamSettings.validHeight(height)).putInt("customFps",fps==30?30:60)
            .putBoolean("customBitrateAuto",auto).putInt("customBitrateKbps",Math.max(2000,Math.min(100000,bitrate))).apply();
    }
}
