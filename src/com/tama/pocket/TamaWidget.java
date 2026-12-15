package com.tama.pocket;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

public class TamaWidget extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            Intent intent = new Intent(context, MainActivity.class);
            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
            PendingIntent pi = PendingIntent.getActivity(context, appWidgetId, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.tama_widget);
            views.setOnClickPendingIntent(R.id.widget_root, pi);
            views.setOnClickPendingIntent(R.id.widget_icon, pi);
            views.setOnClickPendingIntent(R.id.widget_title, pi);
            views.setOnClickPendingIntent(R.id.widget_sub, pi);
            views.setTextViewText(R.id.widget_title, "Tama Pocket");
            views.setTextViewText(R.id.widget_sub, "Tap to open / 탭해서 열기");
            appWidgetManager.updateAppWidget(appWidgetId, views);
        }
    }
}
