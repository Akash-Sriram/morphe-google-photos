package app.morphe.extension.shared.settings;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.morphe.extension.shared.patches.PhenotypeFlagManager.MaterialVectorDrawable;
import app.morphe.extension.shared.patches.PhenotypeFlagManager.Theme;

/**
 * Shared OLED/Light Material 3 UI primitives, semantic tokens, edge-to-edge inset handlers,
 * and unified Hub Switcher across Morphe Settings, Toolkit, and Export Queue.
 */
public final class MorpheUiPrimitives {

    public static final int HUB_SETTINGS = 0;
    public static final int HUB_TOOLKIT = 1;
    public static final int HUB_QUEUE = 2;

    private MorpheUiPrimitives() {}

    public static int dangerFg(Theme theme) {
        return theme.isDark ? 0xFFFF8A80 : 0xFFB3261E;
    }

    public static int dangerBg(Theme theme) {
        return theme.isDark ? 0xFF331416 : 0xFFFDECEC;
    }

    public static int successFg(Theme theme) {
        return theme.isDark ? 0xFF6EE7B7 : 0xFF146C43;
    }

    public static int successBg(Theme theme) {
        return theme.isDark ? 0xFF102C22 : 0xFFE6F4EC;
    }

    public static int hairlineColor(Theme theme) {
        return theme.isDark ? 0x26FFFFFF : 0x16000000;
    }

    public static void applyWindowChrome(Window window, Theme theme) {
        if (window == null || theme == null) return;
        window.setBackgroundDrawable(new ColorDrawable(theme.surface));
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
            window.setStatusBarColor(theme.surface);
            window.setNavigationBarColor(theme.surface);
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            View decor = window.getDecorView();
            int flags = decor.getSystemUiVisibility();
            if (!theme.isDark) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            } else {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
                }
            }
            decor.setSystemUiVisibility(flags);
        }
    }

    public static void applyEdgeToEdgeInsets(View root, View topBar, View scrollTarget,
                                             int sidePadPx, int topBasePadPx,
                                             int bottomBasePadPx, int fallbackStatusPx) {
        if (root == null) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.KITKAT_WATCH) {
            root.setOnApplyWindowInsetsListener((v, insets) -> {
                int top = fallbackStatusPx;
                int bottom = 0;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    int sbTop = insets.getInsets(WindowInsets.Type.statusBars()).top;
                    int cutoutTop = insets.getInsets(WindowInsets.Type.displayCutout()).top;
                    top = Math.max(top, Math.max(sbTop, cutoutTop));
                    int navBottom = insets.getInsets(WindowInsets.Type.navigationBars()).bottom;
                    int cutoutBottom = insets.getInsets(WindowInsets.Type.displayCutout()).bottom;
                    bottom = Math.max(navBottom, cutoutBottom);
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && insets.getDisplayCutout() != null) {
                    top = Math.max(top, Math.max(insets.getSystemWindowInsetTop(), insets.getDisplayCutout().getSafeInsetTop()));
                    bottom = Math.max(insets.getSystemWindowInsetBottom(), insets.getDisplayCutout().getSafeInsetBottom());
                } else {
                    top = Math.max(top, insets.getSystemWindowInsetTop());
                    bottom = insets.getSystemWindowInsetBottom();
                }
                if (topBar != null) {
                    topBar.setPadding(sidePadPx, top + topBasePadPx, sidePadPx, topBasePadPx);
                }
                if (scrollTarget != null) {
                    scrollTarget.setPadding(sidePadPx, scrollTarget.getPaddingTop(), sidePadPx, bottom + bottomBasePadPx);
                }
                return insets;
            });
        }
    }

    public static int resolveFallbackStatusBarHeight(Activity activity, float density) {
        try {
            int resId = activity.getResources().getIdentifier("status_bar_height", "dimen", "android");
            if (resId > 0) {
                int h = activity.getResources().getDimensionPixelSize(resId);
                if (h > 0) return h;
            }
        } catch (Throwable ignored) {}
        return (int) (24 * density);
    }

    public static GradientDrawable roundedDrawable(int color, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(radiusPx);
        gd.setColor(color);
        return gd;
    }

    public static GradientDrawable outlinedDrawable(int fillColor, int strokeColor, int strokePx, float radiusPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setCornerRadius(radiusPx);
        gd.setColor(fillColor);
        if (strokePx > 0 && strokeColor != Color.TRANSPARENT) {
            gd.setStroke(strokePx, strokeColor);
        }
        return gd;
    }

    public static Drawable ripplePillDrawable(int fillColor, int rippleColor, int strokeColor, int strokePx, float radiusPx) {
        GradientDrawable content = outlinedDrawable(fillColor, strokeColor, strokePx, radiusPx);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            GradientDrawable mask = roundedDrawable(Color.WHITE, radiusPx);
            return new RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask);
        }
        return content;
    }

    public static Drawable rowRippleDrawable(Theme theme) {
        int ripple = theme.isDark ? 0x1E5AE3CF : 0x16006A60;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            GradientDrawable mask = new GradientDrawable();
            mask.setColor(Color.WHITE);
            return new RippleDrawable(ColorStateList.valueOf(ripple), null, mask);
        }
        return new ColorDrawable(Color.TRANSPARENT);
    }

    public static Drawable circularRippleDrawable(Theme theme) {
        int ripple = theme.isDark ? 0x26FFFFFF : 0x18000000;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            GradientDrawable mask = new GradientDrawable();
            mask.setShape(GradientDrawable.OVAL);
            mask.setColor(Color.WHITE);
            return new RippleDrawable(ColorStateList.valueOf(ripple), null, mask);
        }
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.OVAL);
        gd.setColor(theme.surfaceContainer);
        return gd;
    }

    public static void clipToRoundedRect(View view, float radiusPx) {
        if (view != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            view.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View v, Outline outline) {
                    outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radiusPx);
                }
            });
            view.setClipToOutline(true);
        }
    }

    public static LinearLayout createOutlinedCard(Activity activity, float density, Theme theme) {
        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, (int) (12 * density));
        card.setLayoutParams(lp);
        float radius = 18 * density;
        card.setBackground(outlinedDrawable(theme.surfaceContainer, theme.cardBorder, (int) Math.max(1, density), radius));
        clipToRoundedRect(card, radius);
        return card;
    }

    public static View createHeaderIconButton(Activity activity, Drawable iconDrawable,
                                              float density, Theme theme,
                                              String contentDescription, Runnable onClick) {
        FrameLayout btn = new FrameLayout(activity);
        int size = (int) (48 * density);
        btn.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setTag("toolkit_no_avatar");
        if (contentDescription != null) {
            btn.setContentDescription(contentDescription);
        }
        btn.setBackground(circularRippleDrawable(theme));

        ImageView iv = new ImageView(activity);
        iv.setImageDrawable(iconDrawable);
        int icSize = (int) (22 * density);
        FrameLayout.LayoutParams ivLp = new FrameLayout.LayoutParams(icSize, icSize, Gravity.CENTER);
        iv.setLayoutParams(ivLp);
        btn.addView(iv);
        if (onClick != null) {
            btn.setOnClickListener(v -> onClick.run());
        }
        return btn;
    }

    /**
     * Builds the unified 3-tab hub switcher (`Settings` | `Toolkit` | `Queue`)
     * with 44dp+ touch targets and live queue counter pill.
     */
    public static LinearLayout buildHubSwitcher(Activity activity, float density, Theme theme,
                                                int activeTab, int queueRemainingCount, boolean queuePaused,
                                                Runnable onSettings, Runnable onToolkit, Runnable onQueue) {
        LinearLayout bar = new LinearLayout(activity);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        int pad = (int) (4 * density);
        bar.setPadding(pad, pad, pad, pad);
        bar.setBackground(outlinedDrawable(theme.card, theme.cardBorder, (int) Math.max(1, density), 16 * density));

        bar.addView(createHubTab(activity, density, theme, MaterialVectorDrawable.TYPE_TUNE,
                "Settings", activeTab == HUB_SETTINGS, null, false, onSettings));
        bar.addView(createHubTab(activity, density, theme, MaterialVectorDrawable.TYPE_TOOLKIT,
                "Toolkit", activeTab == HUB_TOOLKIT, null, false, onToolkit));

        String queueBadge = queueRemainingCount > 0 ? String.valueOf(queueRemainingCount) : null;
        bar.addView(createHubTab(activity, density, theme, MaterialVectorDrawable.TYPE_QUEUE,
                "Queue", activeTab == HUB_QUEUE, queueBadge, queuePaused, onQueue));
        return bar;
    }

    private static View createHubTab(Activity activity, float density, Theme theme,
                                     int iconType, String label, boolean selected,
                                     String badgeText, boolean badgePaused, Runnable onClick) {
        LinearLayout tab = new LinearLayout(activity);
        tab.setOrientation(LinearLayout.HORIZONTAL);
        tab.setGravity(Gravity.CENTER);
        tab.setMinimumHeight((int) (42 * density));
        tab.setPadding((int) (8 * density), (int) (6 * density), (int) (8 * density), (int) (6 * density));
        tab.setClickable(true);
        tab.setFocusable(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tab.setLayoutParams(lp);

        int fg = selected ? theme.onPrimary : theme.textSecondary;
        int fill = selected ? theme.primary : Color.TRANSPARENT;
        int stroke = selected ? theme.primary : Color.TRANSPARENT;
        int ripple = theme.isDark ? 0x225AE3CF : 0x16006A60;
        tab.setBackground(ripplePillDrawable(fill, ripple, stroke, selected ? (int) Math.max(1, density) : 0, 12 * density));

        ImageView iv = new ImageView(activity);
        iv.setImageDrawable(new MaterialVectorDrawable(iconType, fg));
        int icSize = (int) (16 * density);
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(icSize, icSize);
        ivLp.rightMargin = (int) (6 * density);
        iv.setLayoutParams(ivLp);
        tab.addView(iv);

        TextView tv = new TextView(activity);
        tv.setText(label);
        tv.setTextSize(13f);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setTextColor(fg);
        tv.setTypeface(Typeface.create("sans-serif-medium", selected ? Typeface.BOLD : Typeface.NORMAL));
        tab.addView(tv);

        if (badgeText != null && !badgeText.isEmpty()) {
            TextView badge = new TextView(activity);
            badge.setText(badgeText);
            badge.setTextSize(10f);
            badge.setTypeface(null, Typeface.BOLD);
            int badgeBg = selected
                    ? theme.onPrimary
                    : (badgePaused ? theme.surfaceContainer : theme.primary);
            int badgeFg = selected
                    ? theme.primary
                    : (badgePaused ? theme.onPrimaryContainer : theme.onPrimary);
            badge.setTextColor(badgeFg);
            badge.setBackground(roundedDrawable(badgeBg, 9 * density));
            badge.setPadding((int) (5 * density), (int) (1 * density), (int) (5 * density), (int) (1 * density));
            LinearLayout.LayoutParams bLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            bLp.leftMargin = (int) (5 * density);
            badge.setLayoutParams(bLp);
            tab.addView(badge);
        }

        if (onClick != null && !selected) {
            tab.setOnClickListener(v -> onClick.run());
        }
        return tab;
    }

    public static TextView createChipPill(Activity activity, float density, Theme theme,
                                          String text, boolean active, Runnable onClick) {
        TextView chip = new TextView(activity);
        chip.setText(text);
        chip.setTextSize(12.5f);
        chip.setTypeface(Typeface.create("sans-serif-medium", active ? Typeface.BOLD : Typeface.NORMAL));
        chip.setGravity(Gravity.CENTER);
        chip.setSingleLine(true);
        chip.setMinimumHeight((int) (40 * density));
        chip.setPadding((int) (14 * density), (int) (8 * density), (int) (14 * density), (int) (8 * density));
        int fg = active ? theme.onPrimary : theme.textPrimary;
        int fill = active ? theme.primary : theme.surfaceContainer;
        int stroke = active ? theme.primary : theme.cardBorder;
        int ripple = theme.isDark ? 0x225AE3CF : 0x16006A60;
        chip.setTextColor(fg);
        chip.setBackground(ripplePillDrawable(fill, ripple, stroke, (int) Math.max(1, density), 14 * density));
        if (onClick != null) {
            chip.setClickable(true);
            chip.setFocusable(true);
            chip.setOnClickListener(v -> onClick.run());
        }
        return chip;
    }
}
