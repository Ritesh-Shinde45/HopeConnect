package com.ritesh.hoppeconnect;

import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.StaggeredGridLayoutManager;


public class StaggeredOffsetItemDecoration extends RecyclerView.ItemDecoration {

    private final int offsetPx;
    private final int gapPx;

    public StaggeredOffsetItemDecoration(int offsetPx, int gapPx) {
        this.offsetPx = offsetPx;
        this.gapPx    = gapPx;
    }

    @Override
    public void getItemOffsets(@NonNull Rect outRect,
                               @NonNull View view,
                               @NonNull RecyclerView parent,
                               @NonNull RecyclerView.State state) {

        int position = parent.getChildAdapterPosition(view);
        if (position == RecyclerView.NO_ID) return;

        RecyclerView.LayoutParams lp =
                (RecyclerView.LayoutParams) view.getLayoutParams();

        int spanIndex = 0;
        if (lp instanceof StaggeredGridLayoutManager.LayoutParams) {
            spanIndex = ((StaggeredGridLayoutManager.LayoutParams) lp)
                    .getSpanIndex();
        }

        if (spanIndex == 0) {
            outRect.left  = gapPx;
            outRect.right = gapPx / 2;
        } else {
            outRect.left  = gapPx / 2;
            outRect.right = gapPx;
        }

        outRect.bottom = gapPx;

        if (spanIndex == 1) {
            outRect.top = (position <= 1) ? offsetPx : gapPx;
        } else {
            outRect.top = gapPx;
        }
    }
}