package com.m7md.onerec;

import android.app.PendingIntent;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * The Quick Settings button. Tapping it starts a recording (through the consent
 * activity) or stops the one that is running.
 */
public class RecorderTile extends TileService {

    @Override
    public void onStartListening() {
        super.onStartListening();
        render();
    }

    @Override
    public void onClick() {
        super.onClick();
        if (RecorderService.isRecording()) {
            Intent stop = new Intent(this, RecorderService.class).setAction(RecorderService.ACTION_STOP);
            startService(stop);
        } else {
            Intent consent = new Intent(this, ConsentActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (Build.VERSION.SDK_INT >= 34) {
                PendingIntent pi = PendingIntent.getActivity(this, 0, consent,
                        PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
                startActivityAndCollapse(pi);
            } else {
                startActivityAndCollapse(consent);
            }
        }
        render();
    }

    private void render() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }
        boolean on = RecorderService.isRecording();
        tile.setState(on ? Tile.STATE_ACTIVE : Tile.STATE_INACTIVE);
        tile.setLabel(on ? "Recording" : "Screen recorder");
        if (Build.VERSION.SDK_INT >= 29) {
            tile.setSubtitle(on ? (RecorderService.isPaused() ? "Paused" : "Tap to stop") : "Tap to record");
        }
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_tile));
        tile.updateTile();
    }
}
