// GymSheets notification button and rest alarm. SPDX-License-Identifier: GPL-3.0-or-later
package com.ar52015.gymsheet;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class TimerReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String a = i.getAction();
        if (TimerKit.ACT_TOGGLE.equals(a)) TimerKit.button(c, TimerLogic.TOGGLE);
        else if (TimerKit.ACT_SET.equals(a)) TimerKit.button(c, TimerLogic.SET);
        else if (TimerKit.ACT_ALL.equals(a)) TimerKit.button(c, TimerLogic.ALL);
        else if (TimerKit.ACT_ALARM.equals(a)) TimerKit.ring(c, i.getLongExtra("since", -1));
    }
}
