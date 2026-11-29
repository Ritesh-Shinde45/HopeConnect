package com.ritesh.hoppeconnect;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.ColorUtils;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.card.MaterialCardView;

import java.util.List;

public class NotificationAdapter extends RecyclerView.Adapter<NotificationAdapter.VH> {

    public interface OnClickListener {
        void onClick(NotificationModel n);
    }

    private final Context ctx;
    private final List<NotificationModel> items;
    private final OnClickListener listener;

    public NotificationAdapter(Context ctx, List<NotificationModel> items,
                               OnClickListener listener) {
        this.ctx      = ctx;
        this.items    = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(ctx)
                .inflate(R.layout.item_notification, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        NotificationModel n = items.get(pos);

        h.tvTitle.setText(n.title);
        h.tvTitle.setTypeface(null, n.isRead ? Typeface.NORMAL : Typeface.BOLD);
        h.tvBody.setText(n.body);
        h.tvTime.setText(formatRelativeOrDate(n));

        h.dot.setVisibility(n.isRead ? View.GONE : View.VISIBLE);
        h.cardRoot.setAlpha(n.isRead ? 0.78f : 1.0f);

        int accentColor;
        int badgeTextRes;
        int fallbackIconRes;

        if (n.type == NotificationModel.TYPE_ANNOUNCEMENT) {
            accentColor = ContextCompat.getColor(ctx, R.color.status_warning);
            badgeTextRes = R.string.notif_badge_announcement;
            fallbackIconRes = R.drawable.ic_notifications;
        } else if (n.type == NotificationModel.TYPE_MY_REPORT) {
            badgeTextRes = R.string.notif_badge_my_report;
            fallbackIconRes = R.drawable.ic_shield;
            String st = n.statusTag != null ? n.statusTag.toLowerCase() : "";
            if ("rejected".equals(st) || "fake".equals(st)) {
                accentColor = ContextCompat.getColor(ctx, R.color.status_danger);
            } else if ("pending".equals(st)) {
                accentColor = ContextCompat.getColor(ctx, R.color.status_warning);
            } else if ("sighting".equals(st)) {
                accentColor = ContextCompat.getColor(ctx, R.color.status_info);
            } else {
                accentColor = ContextCompat.getColor(ctx, R.color.status_success);
            }
        } else {
            accentColor = ContextCompat.getColor(ctx, R.color.status_info);
            badgeTextRes = R.string.notif_badge_report;
            fallbackIconRes = R.drawable.ic_report;
        }

        h.viewAccentBar.setBackgroundColor(accentColor);
        h.tvBadge.setText(ctx.getString(badgeTextRes));
        h.tvBadge.setTextColor(accentColor);

        int tintBg = ColorUtils.setAlphaComponent(accentColor, 30);
        GradientDrawable badgeBg = new GradientDrawable();
        badgeBg.setColor(tintBg);
        badgeBg.setCornerRadius(ctx.getResources().getDisplayMetrics().density * 6f);
        h.tvBadge.setBackground(badgeBg);

        if (n.photoUrl != null && !n.photoUrl.isEmpty()) {
            h.ivPhoto.setVisibility(View.VISIBLE);
            h.ivTypeIcon.setVisibility(View.GONE);
            h.iconContainer.setBackgroundColor(Color.TRANSPARENT);
            Glide.with(ctx)
                    .load(n.photoUrl)
                    .placeholder(R.drawable.person_placeholder)
                    .error(R.drawable.person_placeholder)
                    .centerCrop()
                    .into(h.ivPhoto);
        } else {
            h.ivPhoto.setVisibility(View.GONE);
            h.ivTypeIcon.setVisibility(View.VISIBLE);
            h.ivTypeIcon.setImageResource(fallbackIconRes);
            h.ivTypeIcon.setColorFilter(accentColor);

            GradientDrawable iconBg = new GradientDrawable();
            iconBg.setColor(tintBg);
            iconBg.setCornerRadius(ctx.getResources().getDisplayMetrics().density * 10f);
            h.iconContainer.setBackground(iconBg);
        }

        h.itemView.setOnClickListener(v -> {
            int adapterPos = h.getBindingAdapterPosition();
            n.isRead = true;
            if (adapterPos != RecyclerView.NO_POSITION) {
                notifyItemChanged(adapterPos);
            }
            if (listener != null) listener.onClick(n);
        });
    }

    private String formatRelativeOrDate(NotificationModel n) {
        if (n.timestampMs > 0) {
            long diff = System.currentTimeMillis() - n.timestampMs;
            if (diff >= 0 && diff < 60_000L) {
                return ctx.getString(R.string.notif_just_now);
            } else if (diff >= 0 && diff < 3_600_000L) {
                long mins = Math.max(1L, diff / 60_000L);
                return ctx.getString(R.string.notif_mins_ago, mins);
            } else if (diff >= 0 && diff < 86_400_000L) {
                long hrs = Math.max(1L, diff / 3_600_000L);
                return ctx.getString(R.string.notif_hours_ago, hrs);
            }
        }
        return (n.time != null && !n.time.isEmpty()) ? n.time : "—";
    }

    @Override
    public int getItemCount() { return items.size(); }

    static class VH extends RecyclerView.ViewHolder {
        MaterialCardView cardRoot;
        View viewAccentBar, dot;
        FrameLayout iconContainer;
        ImageView ivPhoto, ivTypeIcon;
        TextView tvTitle, tvBody, tvTime, tvBadge;

        VH(View v) {
            super(v);
            cardRoot      = v.findViewById(R.id.cardNotifRoot);
            viewAccentBar = v.findViewById(R.id.viewAccentBar);
            iconContainer = v.findViewById(R.id.iconContainer);
            ivPhoto       = v.findViewById(R.id.ivPhoto);
            ivTypeIcon    = v.findViewById(R.id.ivTypeIcon);
            tvTitle       = v.findViewById(R.id.tvTitle);
            tvBody        = v.findViewById(R.id.tvBody);
            tvTime        = v.findViewById(R.id.tvTime);
            tvBadge       = v.findViewById(R.id.tvBadge);
            dot           = v.findViewById(R.id.dotIndicator);
        }
    }
}
