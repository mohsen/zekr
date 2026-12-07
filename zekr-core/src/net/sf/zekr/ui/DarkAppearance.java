package net.sf.zekr.ui;

import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.custom.CTabFolder;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.List;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;

/**
 * Applies Layl's palette to SWT controls. The browser content has its own theme.
 */
public final class DarkAppearance {
    private static final String INSTANCE_KEY = DarkAppearance.class.getName();
    private static final String ORIGINAL_KEY = INSTANCE_KEY + ".original";

    private final Display display;
    private final Color background;
    private final Color inputBackground;
    private final Color foreground;
    private final Color border;
    private final Color scopedLight;
    private final Color focusedLight;
    private final Color scopedDark;
    private final Color focusedDark;
    private boolean dark;

    private DarkAppearance(Display display) {
        this.display = display;
        background = new Color(display, 29, 43, 52);
        inputBackground = new Color(display, 38, 55, 64);
        foreground = new Color(display, 236, 241, 233);
        border = new Color(display, 54, 75, 85);
        scopedLight = new Color(display, 255, 238, 238);
        focusedLight = new Color(display, 225, 230, 255);
        scopedDark = new Color(display, 95, 67, 69);
        focusedDark = new Color(display, 63, 88, 97);
        display.addFilter(SWT.Paint, event -> {
            if (dark && event.widget instanceof Control) {
                Control control = (Control) event.widget;
                if (!(control instanceof Browser) && control.getData(ORIGINAL_KEY) == null) {
                    applyControl(control, true);
                }
            }
        });
        display.addFilter(SWT.Show, event -> {
            if (dark && event.widget instanceof Control) {
                applyControl((Control) event.widget, true);
            }
        });
        display.disposeExec(() -> {
            background.dispose();
            inputBackground.dispose();
            foreground.dispose();
            border.dispose();
            scopedLight.dispose();
            focusedLight.dispose();
            scopedDark.dispose();
            focusedDark.dispose();
        });
    }

    public static void setTheme(Display display, String themeId) {
        if (display == null || display.isDisposed()) return;
        DarkAppearance appearance = (DarkAppearance) display.getData(INSTANCE_KEY);
        if (appearance == null) {
            appearance = new DarkAppearance(display);
            display.setData(INSTANCE_KEY, appearance);
        }
        appearance.setDark("layl".equals(themeId));
    }

    /** Update a search or focus highlight without disposing a shared control color. */
    public static void setHighlight(Control control, boolean active, boolean searchScope) {
        if (control == null || control.isDisposed()) return;
        DarkAppearance appearance = (DarkAppearance) control.getDisplay().getData(INSTANCE_KEY);
        if (appearance == null) {
            setTheme(control.getDisplay(), null);
            appearance = (DarkAppearance) control.getDisplay().getData(INSTANCE_KEY);
        }
        if (!active) {
            control.setBackground(appearance.dark ? appearance.inputBackground : null);
        } else if (appearance.dark) {
            control.setBackground(searchScope ? appearance.scopedDark : appearance.focusedDark);
        } else {
            control.setBackground(searchScope ? appearance.scopedLight : appearance.focusedLight);
        }
    }

    private void setDark(boolean enabled) {
        dark = enabled;
        display.setDarkThemePreferred(enabled);
        display.setData("org.eclipse.swt.internal.win32.useDarkModeExplorerTheme", enabled);
        display.setData("org.eclipse.swt.internal.win32.menuBarForegroundColor", enabled ? foreground : null);
        display.setData("org.eclipse.swt.internal.win32.menuBarBackgroundColor", enabled ? background : null);
        display.setData("org.eclipse.swt.internal.win32.menuBarBorderColor", enabled ? border : null);
        display.setData("org.eclipse.swt.internal.win32.Table.headerLineColor", enabled ? border : null);
        for (Shell shell : display.getShells()) {
            applyControl(shell, enabled);
        }
    }

    private void applyControl(Control control, boolean enabled) {
        if (control.isDisposed() || control instanceof Browser) return;
        if (enabled) {
            if (control.getData(ORIGINAL_KEY) == null) {
                control.setData(ORIGINAL_KEY, new Color[] { control.getBackground(), control.getForeground() });
            }
            Color surface = control instanceof Text || control instanceof Combo || control instanceof Spinner
                    || control instanceof Table || control instanceof Tree || control instanceof List
                    ? inputBackground : background;
            control.setBackground(surface);
            control.setForeground(foreground);
            if (control instanceof CTabFolder) {
                ((CTabFolder) control).setSelectionBackground(inputBackground);
                ((CTabFolder) control).setSelectionForeground(foreground);
            }
        } else {
            Color[] original = (Color[]) control.getData(ORIGINAL_KEY);
            if (original != null) {
                control.setBackground(original[0].isDisposed() ? null : original[0]);
                control.setForeground(original[1].isDisposed() ? null : original[1]);
                control.setData(ORIGINAL_KEY, null);
                if (control instanceof CTabFolder) {
                    ((CTabFolder) control).setSelectionBackground((Color) null);
                    ((CTabFolder) control).setSelectionForeground(null);
                }
            }
        }
        if (control instanceof Composite) {
            for (Control child : ((Composite) control).getChildren()) {
                applyControl(child, enabled);
            }
        }
    }
}
