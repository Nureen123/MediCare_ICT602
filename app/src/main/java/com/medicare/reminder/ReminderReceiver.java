package com.medicare.reminder;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

public class ReminderReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context context, Intent intent) {
        long id=intent.getLongExtra("item_id", -1);
        if(id == -1) id = intent.getIntExtra("item_id", -1);
        if(id < 0) return;
        String action=intent.getAction();
        if(Reminders.ACTION_TAKEN.equals(action) || Reminders.ACTION_SKIP.equals(action)) {
            MedicareDb db=new MedicareDb(context);
            boolean taken=Reminders.ACTION_TAKEN.equals(action);
            db.logDose(id,taken?"Taken":"Skipped");
            NotificationManager nm=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
            if(nm!=null) nm.cancel((int)id);
            return;
        }
        if(Reminders.ACTION_SNOOZE.equals(action)) {
            Reminders.snooze(context,id);
            NotificationManager nm=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
            if(nm!=null) nm.cancel((int)id);
            return;
        }
        String kind=intent.getStringExtra("kind");
        boolean appointment="appointment".equals(kind);
        if(!appointment && !"snooze".equals(kind)) Reminders.scheduleMedicine(context,id);
        if(!context.getSharedPreferences("MainActivity",Context.MODE_PRIVATE).getBoolean("notifications",true)) return;
        if(Build.VERSION.SDK_INT>=33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED) return;
        MedicareDb db=new MedicareDb(context);
        String title, content;
        if(appointment) {
            MedicareDb.Appointment a=db.appointment(id);
            if(a==null) return;
            String loc = (a.location == null || a.location.trim().isEmpty()) ? "Hospital not specified" : a.location.trim();
            title="Appointment Reminder: " + a.title;
            content="Hospital: " + loc + "  ·  " + a.date + " at " + a.time;
        } else {
            MedicareDb.Medicine m=db.medicine(id);
            if(m==null || db.hasLoggedToday(id)) return;
            title="Time to take " + m.name;
            content=m.dosage + " · " + m.time;
        }
        Reminders.createChannel(context);
        Intent open=new Intent(context,MainActivity.class);
        if(!appointment) {
            open.putExtra("open_alarm",true);
            open.putExtra("medicine_id",id);
        } else {
            open.putExtra("open_appt_alarm",true);
            open.putExtra("appointment_id",id);
        }
        open.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        int imm=PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT;
        PendingIntent click=PendingIntent.getActivity(context,appointment?500000+(int)id:(int)id,open,imm);
        Notification.Builder b=new Notification.Builder(context,Reminders.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_medicare).setContentTitle(title).setContentText(content)
                .setStyle(new Notification.BigTextStyle().bigText(content))
                .setAutoCancel(true).setContentIntent(click).setPriority(Notification.PRIORITY_HIGH);
        if(!appointment) {
            b.addAction(0,"Taken", action(context,id,Reminders.ACTION_TAKEN,1000000));
            b.addAction(0,"Snooze",action(context,id,Reminders.ACTION_SNOOZE,1200000));
        }
        NotificationManager nm=(NotificationManager)context.getSystemService(Context.NOTIFICATION_SERVICE);
        if(nm!=null) nm.notify(appointment?500000+(int)id:(int)id,b.build());
    }
    private PendingIntent action(Context c,long id,String action,int offset) {
        Intent i=new Intent(c,ReminderReceiver.class);
        i.setAction(action); i.putExtra("item_id",id);
        return PendingIntent.getBroadcast(c,offset+(int)id,i,PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }
}
