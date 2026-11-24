package com.quackshot.ra;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import com.quackshot.R;

import java.util.List;

public class AchievementAdapter extends BaseAdapter {
    private final Context context;
    private final List<Achievement> achievements;
    private final LayoutInflater inflater;
    private final BadgeImageLoader badgeLoader;

    public AchievementAdapter(Context context, List<Achievement> achievements) {
        this.context = context;
        this.achievements = achievements;
        this.inflater = LayoutInflater.from(context);
        this.badgeLoader = BadgeImageLoader.getInstance(context);
    }

    @Override
    public int getCount() {
        return achievements.size();
    }

    @Override
    public Achievement getItem(int position) {
        return achievements.get(position);
    }

    @Override
    public long getItemId(int position) {
        return achievements.get(position).getId();
    }

    private static class ViewHolder {
        ImageView badgeImageView;
        TextView titleTextView;
        TextView descriptionTextView;
        TextView pointsTextView;
        TextView statusTextView;
    }

    @Override
    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            convertView = inflater.inflate(R.layout.item_achievement, parent, false);
            holder = new ViewHolder();
            holder.badgeImageView = (ImageView) convertView.findViewById(R.id.achievement_badge);
            holder.titleTextView = (TextView) convertView.findViewById(R.id.achievement_title);
            holder.descriptionTextView = (TextView) convertView.findViewById(R.id.achievement_description);
            holder.pointsTextView = (TextView) convertView.findViewById(R.id.achievement_points);
            holder.statusTextView = (TextView) convertView.findViewById(R.id.achievement_status);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        Achievement item = getItem(position);
        holder.titleTextView.setText(item.getTitle());
        holder.descriptionTextView.setText(item.getDescription());
        holder.pointsTextView.setText(item.getPoints() + " pts");

        boolean unlocked = item.isUnlocked();
        if (unlocked) {
            holder.titleTextView.setTextColor(Color.WHITE);
            holder.statusTextView.setText("✔ Desbloqueada");
            holder.statusTextView.setTextColor(Color.parseColor("#4CAF50")); // Verde
            holder.badgeImageView.setAlpha(1.0f);
        } else {
            holder.titleTextView.setTextColor(Color.parseColor("#CCCCCC"));
            holder.statusTextView.setText("🔒 Bloqueada");
            holder.statusTextView.setTextColor(Color.parseColor("#888899"));
            holder.badgeImageView.setAlpha(0.6f);
        }

        // Carregar ícone dinâmico do RetroAchievements
        badgeLoader.loadBadge(item.getBadgeName(), unlocked, holder.badgeImageView, R.drawable.ic_trophy);

        return convertView;
    }
}
