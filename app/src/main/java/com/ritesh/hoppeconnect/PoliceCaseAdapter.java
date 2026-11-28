package com.ritesh.hoppeconnect;

import android.content.Context;
import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.bumptech.glide.Glide;
import com.google.android.material.button.MaterialButton;

import java.util.List;
import java.util.Locale;

public class PoliceCaseAdapter extends RecyclerView.Adapter<PoliceCaseAdapter.VH> {

    public interface Listener {
        void onVerifyFir(ReportModel model);
        void onMarkFound(ReportModel model);
        void onOpenDetail(ReportModel model);
    }

    private final Context ctx;
    private final List<ReportModel> items;
    private final Listener listener;

    public PoliceCaseAdapter(Context ctx, List<ReportModel> items, Listener listener) {
        this.ctx      = ctx;
        this.items    = items;
        this.listener = listener;
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(ctx).inflate(R.layout.item_police_case, parent, false);
        return new VH(v);
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int pos) {
        ReportModel m = items.get(pos);
        String status = m.status != null ? m.status.toLowerCase(Locale.ROOT) : "pending";

        h.tvName.setText(m.name != null ? m.name : "Unknown");
        String meta = (m.age > 0 ? m.age + " yrs" : "Age N/A")
                + (m.gender != null && !m.gender.isEmpty() ? " • " + m.gender : "")
                + (m.missingSince != null && !m.missingSince.isEmpty() ? " • " + m.missingSince : "");
        h.tvMeta.setText(meta);
        h.tvDesc.setText(m.description != null && !m.description.isEmpty()
                ? m.description : "No description");

        long now = System.currentTimeMillis();
        if (("active".equals(status) || "pending".equals(status))
                && DateUtils.isWithinCritical72Hours(m.createdAt, now)) {
            h.tvUrgency.setVisibility(View.VISIBLE);
            h.tvUrgency.setText(DateUtils.formatCriticalWindowBadge(m.createdAt, now));
        } else {
            h.tvUrgency.setVisibility(View.GONE);
        }

        h.tvStatus.setText(status.toUpperCase(Locale.ROOT));
        int statusColor;
        switch (status) {
            case "active":   statusColor = Color.parseColor("#DC2626"); break;
            case "found":
            case "resolved": statusColor = Color.parseColor("#16A34A"); break;
            case "fake":
            case "rejected": statusColor = Color.parseColor("#6B7280"); break;
            default:         statusColor = Color.parseColor("#D97706"); break;
        }
        h.tvStatus.setBackgroundColor(statusColor);

        if (m.photoUrls != null && !m.photoUrls.isEmpty()) {
            Glide.with(ctx)
                    .load(m.photoUrls.get(0))
                    .placeholder(R.drawable.person_placeholder)
                    .error(R.drawable.person_placeholder)
                    .centerCrop()
                    .into(h.ivPhoto);
        } else {
            h.ivPhoto.setImageResource(R.drawable.person_placeholder);
        }

        h.btnVerify.setVisibility("pending".equals(status) ? View.VISIBLE : View.GONE);
        h.btnFound.setVisibility(("active".equals(status) || "pending".equals(status))
                ? View.VISIBLE : View.GONE);

        h.btnVerify.setOnClickListener(v -> listener.onVerifyFir(m));
        h.btnFound.setOnClickListener(v -> listener.onMarkFound(m));
        h.btnDetails.setOnClickListener(v -> listener.onOpenDetail(m));
        h.itemView.setOnClickListener(v -> listener.onOpenDetail(m));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        ImageView ivPhoto;
        TextView tvName, tvMeta, tvUrgency, tvStatus, tvDesc;
        MaterialButton btnVerify, btnFound, btnDetails;

        VH(@NonNull View v) {
            super(v);
            ivPhoto    = v.findViewById(R.id.ivPolicePhoto);
            tvName     = v.findViewById(R.id.tvPoliceName);
            tvMeta     = v.findViewById(R.id.tvPoliceMeta);
            tvUrgency  = v.findViewById(R.id.tvPoliceUrgency);
            tvStatus   = v.findViewById(R.id.tvPoliceStatus);
            tvDesc     = v.findViewById(R.id.tvPoliceDesc);
            btnVerify  = v.findViewById(R.id.btnPoliceVerify);
            btnFound   = v.findViewById(R.id.btnPoliceFound);
            btnDetails = v.findViewById(R.id.btnPoliceDetails);
        }
    }
}
