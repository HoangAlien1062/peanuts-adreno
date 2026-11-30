package dev.peanuts.controls;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import dev.peanuts.ingame.Look;

/**
 * PEANUTS: compact floating in-game toolbar for the per-button on-screen controls editor.
 * Built strictly with Android Framework views (no AndroidX). Can dock at the top or bottom edge
 * so it never blocks controls the player is repositioning.
 */
public final class ControlsEditorBar extends LinearLayout {

    public interface Callbacks {
        void onScaleChanged(float scale);
        void onOpacityChanged(float opacity);
        void onOpacityResetToGlobal();
        void onToggleSelectedHidden();
        void onSetHidden(int index, boolean hidden);
        void onCyclePicturePos();
        void onResetSelected();
        void onResetAll();
        void onCancel();
        void onSave();
        String[] controlNames();
        boolean[] controlHidden();
    }

    private final Callbacks cb;
    private final TextView titleView;
    private final TextView hideBtn;
    private final TextView listBtn;
    private final TextView picBtn;
    private final TextView dockBtn;
    private final TextView sizeLabel;
    private final SeekBar sizeBar;
    private final TextView opLabel;
    private final SeekBar opBar;
    private boolean syncing;
    private boolean dockedBottom;
    private int currentSel = -1;

    public ControlsEditorBar(Context c, Callbacks cb) {
        super(c);
        this.cb = cb;
        setOrientation(VERTICAL);
        setClickable(true);
        setElevation(Look.dp(c, 12));
        int ph = Look.dp(c, 10), pv = Look.dp(c, 6);
        setPadding(ph, pv, ph, pv);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xEB1B1C1F);
        bg.setCornerRadius(Look.dp(c, 14));
        bg.setStroke(Math.max(1, Look.dp(c, 1)), 0x66FFD54F);
        setBackground(bg);

        // Row 1: selected control + action chips
        LinearLayout row1 = new LinearLayout(c);
        row1.setOrientation(HORIZONTAL);
        row1.setGravity(Gravity.CENTER_VERTICAL);

        titleView = text(c, 13, Look.YELLOW, true);
        titleView.setSingleLine(true);
        titleView.setPadding(Look.dp(c, 2), 0, Look.dp(c, 8), 0);
        row1.addView(titleView, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        hideBtn = chip(c, "Hide", Look.ROW, Look.TEXT, v -> cb.onToggleSelectedHidden());
        row1.addView(hideBtn, chipLp(c));

        listBtn = chip(c, "Buttons", Look.ROW, Look.TEXT, v -> openVisibilityDialog());
        row1.addView(listBtn, chipLp(c));

        picBtn = chip(c, "Pic: Mid", Look.ROW, Look.QUIET, v -> cb.onCyclePicturePos());
        row1.addView(picBtn, chipLp(c));

        dockBtn = chip(c, "⇅", Look.ROW, Look.TEXT, v -> setDockedBottom(!dockedBottom));
        dockBtn.setContentDescription("Move toolbar between top and bottom");
        row1.addView(dockBtn, chipLp(c));

        TextView resetBtn = chip(c, "Reset", Look.ROW, Look.BAD, v -> openResetDialog());
        row1.addView(resetBtn, chipLp(c));

        TextView cancelBtn = chip(c, "Cancel", Look.ROW, Look.QUIET, v -> cb.onCancel());
        row1.addView(cancelBtn, chipLp(c));

        TextView saveBtn = chip(c, "Save", Look.YELLOW, Look.ON_YELLOW, v -> cb.onSave());
        saveBtn.setTypeface(Typeface.DEFAULT_BOLD);
        row1.addView(saveBtn, chipLp(c));

        addView(row1, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Row 2: Size + Opacity sliders
        LinearLayout row2 = new LinearLayout(c);
        row2.setOrientation(HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        LayoutParams r2lp = new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        r2lp.topMargin = Look.dp(c, 4);

        sizeLabel = text(c, 12, Look.TEXT, false);
        sizeLabel.setSingleLine(true);
        sizeLabel.setMinWidth(Look.dp(c, 74));
        row2.addView(sizeLabel, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        sizeBar = new SeekBar(c);
        sizeBar.setMax(150);   // 50..200 % (or 60..150 % for global)
        sizeBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int p, boolean user) {
                if (syncing || !user) return;
                float min = currentSel >= 0 ? 50f : 60f;
                float sc = (min + p) / 100f;
                sizeLabel.setText("Size " + Math.round(sc * 100) + "%");
                cb.onScaleChanged(sc);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        LayoutParams sbLp = new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        sbLp.rightMargin = Look.dp(c, 10);
        row2.addView(sizeBar, sbLp);

        opLabel = text(c, 12, Look.TEXT, false);
        opLabel.setSingleLine(true);
        opLabel.setMinWidth(Look.dp(c, 84));
        opLabel.setOnClickListener(v -> {
            if (currentSel >= 0) cb.onOpacityResetToGlobal();
        });
        row2.addView(opLabel, new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        opBar = new SeekBar(c);
        opBar.setMax(90);   // 10..100 %
        opBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int p, boolean user) {
                if (syncing || !user) return;
                float op = (10 + p) / 100f;
                opLabel.setText("Alpha " + Math.round(op * 100) + "%");
                cb.onOpacityChanged(op);
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });
        row2.addView(opBar, new LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        addView(row2, r2lp);
        setVisibility(GONE);
    }

    public FrameLayout.LayoutParams defaultLayoutParams() {
        Context c = getContext();
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                (dockedBottom ? Gravity.BOTTOM : Gravity.TOP) | Gravity.CENTER_HORIZONTAL);
        int m = Look.dp(c, 8);
        lp.topMargin = m;
        lp.bottomMargin = m;
        lp.leftMargin = m;
        lp.rightMargin = m;
        return lp;
    }

    public void setDockedBottom(boolean bottom) {
        dockedBottom = bottom;
        ViewGroup.LayoutParams raw = getLayoutParams();
        if (raw instanceof FrameLayout.LayoutParams) {
            ((FrameLayout.LayoutParams) raw).gravity = (bottom ? Gravity.BOTTOM : Gravity.TOP) | Gravity.CENTER_HORIZONTAL;
            setLayoutParams(raw);
        }
        dockBtn.setText(bottom ? "↑" : "↓");
    }

    public void updateState(int selIndex, String selName, boolean selHidden,
                            float scale, float opacity, boolean perButtonOpacity,
                            float picY, int visibleCount, int totalCount) {
        syncing = true;
        currentSel = selIndex;
        if (selIndex >= 0 && selName != null) {
            titleView.setText(selName + (selHidden ? " (hidden)" : ""));
            hideBtn.setVisibility(VISIBLE);
            hideBtn.setText(selHidden ? "Show" : "Hide");
            hideBtn.setTextColor(selHidden ? Look.YELLOW : Look.TEXT);
            sizeBar.setMax(150);   // 50..200 %
            sizeBar.setProgress(Math.max(0, Math.min(150, Math.round(scale * 100f) - 50)));
            sizeLabel.setText("Size " + Math.round(scale * 100f) + "%");
            opLabel.setText((perButtonOpacity ? "Alpha " : "Alpha* ") + Math.round(opacity * 100f) + "%");
        } else {
            titleView.setText("All controls");
            hideBtn.setVisibility(GONE);
            sizeBar.setMax(90);    // 60..150 % global
            sizeBar.setProgress(Math.max(0, Math.min(90, Math.round(scale * 100f) - 60)));
            sizeLabel.setText("Size " + Math.round(scale * 100f) + "%");
            opLabel.setText("Alpha " + Math.round(opacity * 100f) + "%");
        }
        opBar.setProgress(Math.max(0, Math.min(90, Math.round(opacity * 100f) - 10)));
        listBtn.setText("Buttons " + visibleCount + "/" + totalCount);
        picBtn.setText(picY < 0.25f ? "Pic: Top" : picY > 0.75f ? "Pic: Bot" : "Pic: Mid");
        syncing = false;
    }

    private void openVisibilityDialog() {
        String[] names = cb.controlNames();
        boolean[] hidden = cb.controlHidden();
        if (names == null || hidden == null || names.length == 0) return;
        boolean[] shown = new boolean[names.length];
        for (int i = 0; i < names.length; i++) shown[i] = !hidden[i];
        new AlertDialog.Builder(getContext())
                .setTitle("Show / hide individual buttons")
                .setMultiChoiceItems(names, shown, (d, which, isChecked) -> cb.onSetHidden(which, !isChecked))
                .setPositiveButton("Done", null)
                .show();
    }

    private void openResetDialog() {
        if (currentSel >= 0) {
            new AlertDialog.Builder(getContext())
                    .setTitle("Reset controls layout")
                    .setItems(new String[] {"Reset selected button", "Reset all buttons to default"}, (d, which) -> {
                        if (which == 0) cb.onResetSelected();
                        else cb.onResetAll();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        } else {
            new AlertDialog.Builder(getContext())
                    .setTitle("Reset all controls?")
                    .setMessage("Restores all button positions, sizes, opacity and visibility to default.")
                    .setPositiveButton("Reset all", (d, w) -> cb.onResetAll())
                    .setNegativeButton("Cancel", null)
                    .show();
        }
    }

    private static TextView text(Context c, float sp, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setTypeface(bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        t.setIncludeFontPadding(false);
        return t;
    }

    private static TextView chip(Context c, String label, int bgColor, int textColor, OnClickListener l) {
        TextView t = text(c, 12, textColor, false);
        t.setText(label);
        t.setSingleLine(true);
        t.setGravity(Gravity.CENTER);
        t.setBackground(Look.round(bgColor, Look.dp(c, 8)));
        int ph = Look.dp(c, 9), pv = Look.dp(c, 5);
        t.setPadding(ph, pv, ph, pv);
        t.setMinHeight(Look.dp(c, 30));
        t.setClickable(true);
        t.setOnClickListener(l);
        return t;
    }

    private static LayoutParams chipLp(Context c) {
        LayoutParams lp = new LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = Look.dp(c, 5);
        return lp;
    }
}
