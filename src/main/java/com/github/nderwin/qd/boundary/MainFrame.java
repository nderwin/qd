package com.github.nderwin.qd.boundary;

import com.github.nderwin.qd.control.ExitEvent;
import com.github.nderwin.qd.control.I18n;
import com.github.nderwin.qd.control.UserPreferencesStore;
import com.github.nderwin.qd.spi.boundary.ContentContributor;
import com.github.nderwin.qd.spi.boundary.MenuContributor;
import com.github.nderwin.qd.spi.boundary.ToolbarContributor;
import io.quarkiverse.desktop.awt.DesktopStartupEvent;
import io.quarkiverse.desktop.awt.RunOnEdt;
import io.quarkus.logging.Log;
import jakarta.enterprise.event.Observes;
import jakarta.enterprise.inject.Instance;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import javax.swing.Timer;

import static javax.swing.JComponent.WHEN_IN_FOCUSED_WINDOW;
import static javax.swing.WindowConstants.HIDE_ON_CLOSE;

import module java.base;
import module java.desktop;

@Singleton
public class MainFrame extends JFrame {

    private static final int MIN_HEIGHT = 200;

    private static final int MIN_WIDTH = 300;

    private static final double SCREEN_PERCENTAGE_DEFAULT = 0.45;

    private static final int MAXIMIZATION_THRESHOLD = 8;

    @Inject
    Instance<MenuContributor> menuContributors;

    @Inject
    Instance<ToolbarContributor> toolBarContributors;

    @Inject
    Instance<ContentContributor> contentContributors;

    @Inject
    I18n i18n;

    @Inject
    IconManager iconManager;

    @Inject
    UserPreferencesStore prefStore;

    @Inject
    Instance<AboutPanel> aboutPanel;

    @Inject
    Instance<PreferencesPanel> panel;

    private JDialog dialog;

    private JDialog aboutDialog;

    /**
     * Last trusted, non-maximized window geometry (what gets persisted).
     */
    private WindowGeometry geometry;

    /**
     * Latest component geometry pending confirmation. Never persisted directly.
     */
    private WindowGeometry candidateGeometry;

    private volatile int trackedState = Frame.NORMAL;

    private Timer geometryTimer;

    private volatile boolean geometryInitialized;

    void open(@Observes final DesktopStartupEvent evt) {
        initComponents();

        var config = getGraphicsConfiguration();
        var bounds = config.getBounds();

        int targetWidth = (int) Math.floor(bounds.width * SCREEN_PERCENTAGE_DEFAULT);
        int targetHeight = (int) Math.floor(bounds.height * SCREEN_PERCENTAGE_DEFAULT);

        int finalWidth = Math.max(getMinimumSize().width, targetWidth);
        int finalHeight = Math.max(getMinimumSize().height, targetHeight);

        setPreferredSize(new Dimension(finalWidth, finalHeight));

        pack();

        var restored = prefStore.loadWindowPersistence();
        if (restored.isPresent() && isOnScreen(restored.get().restoredBounds())) {
            var restoredGeometry = fitToScreen(clampToMinimum(restored.get().restoredBounds()));
            geometry = restoredGeometry;
            trackedState = restored.get().extendedState();

            setLocationByPlatform(false);
            setBounds(
                    restoredGeometry.x(),
                    restoredGeometry.y(),
                    restoredGeometry.w(),
                    restoredGeometry.h()
            );

            if (Frame.NORMAL != trackedState) {
                setExtendedState(trackedState);
            }

            Log.debug("Restored window geometry: " + geometry + " state=" + trackedState);
        } else {
            setLocationByPlatform(true);
        }

        geometryTimer = new Timer(250, e -> persistPreferences());
        geometryTimer.setRepeats(false);
        geometryTimer.setCoalesce(true);

        installWindowListeners();

        setVisible(true);
    }

    @RunOnEdt
    void onExit(@Observes final ExitEvent event) {
        flushPreferences();
        dispatchEvent(new WindowEvent(this, WindowEvent.WINDOW_CLOSING));
    }

    @RunOnEdt
    void onAbout(@Observes final AboutEvent event) {
        if (null == aboutDialog) {
            aboutDialog = new JDialog(
                    this,
                    i18n.getMessage("dialog.about.title"),
                    true
            );
            aboutDialog.setResizable(false);
            aboutDialog.setDefaultCloseOperation(HIDE_ON_CLOSE);
            SwingUtilities.updateComponentTreeUI(aboutPanel.get());
            aboutDialog.add(aboutPanel.get());
            aboutDialog.getRootPane().setDefaultButton(aboutPanel.get().getCloseButton());

            var escape = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
            aboutDialog.getRootPane().registerKeyboardAction(
                    ae -> aboutPanel.get().getCloseButton().doClick(),
                    escape,
                    WHEN_IN_FOCUSED_WINDOW
            );

            aboutDialog.pack();
        } else {
            SwingUtilities.updateComponentTreeUI(aboutDialog);
            aboutDialog.validate();
        }

        aboutDialog.setLocationRelativeTo(this);
        aboutDialog.setVisible(true);
    }

    @RunOnEdt
    void onPreferences(@Observes final PreferencesEvent event) {
        final var current = prefStore.loadLookAndFeel();
        panel.get().setSelectedLookAndFeel(null == current ? LafSupport.DEFAULT_LAF : current);

        if (null == dialog) {
            dialog = new JDialog(
                    this,
                    i18n.getMessage("dialog.preferences.title"),
                    true
            );
            dialog.setResizable(false);
            dialog.setDefaultCloseOperation(HIDE_ON_CLOSE);
            SwingUtilities.updateComponentTreeUI(panel.get());
            dialog.add(panel.get());

            final var okButton = panel.get().getOkButton();
            okButton.addActionListener(ae -> {
                final var selected = panel.get().getSelectedLookAndFeel();
                if (null == selected) {
                    return;
                }

                LafSupport.apply(selected);
                prefStore.saveLookAndFeel(selected);
                dialog.setVisible(false);
            });

            final var cancelButton = panel.get().getCancelButton();
            cancelButton.addActionListener(ae -> dialog.setVisible(false));

            dialog.getRootPane().setDefaultButton(okButton);

            final var escape = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);
            dialog.getRootPane().registerKeyboardAction(
                    ae -> cancelButton.doClick(),
                    escape,
                    WHEN_IN_FOCUSED_WINDOW
            );

            dialog.pack();
        } else {
            SwingUtilities.updateComponentTreeUI(dialog);
            dialog.validate();
        }

        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    private void installWindowListeners() {
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(final WindowEvent e) {
                geometryInitialized = true;

                if (null == geometry && Frame.NORMAL == trackedState && !looksMaximized()) {
                    geometry = new WindowGeometry(getX(), getY(), getWidth(), getHeight());
                    Log.debug("Captured initial normal geometry: " + geometry);
                }
            }

            @Override
            public void windowClosing(final WindowEvent e) {
                flushPreferences();
            }
        });

        addWindowStateListener(wsl -> {
            int oldState = wsl.getOldState();
            int newState = wsl.getNewState();

            if (Frame.NORMAL == oldState && Frame.NORMAL != newState) {
                // Preserve the last trusted (non-maximized) geometry instead of
                // capturing the possibly-already-maximized current bounds.
                if (null == geometry && null != candidateGeometry && !isScreenSized(candidateGeometry)) {
                    geometry = candidateGeometry;
                }
                if (null == geometry) {
                    geometry = new WindowGeometry(getX(), getY(), getWidth(), getHeight());
                    Log.debug("Fallback captured geometry on state change: " + geometry);
                } else {
                    Log.debug("Preserving normal geometry during state change: " + geometry);
                }

                candidateGeometry = null;

                if (null != geometryTimer && geometryTimer.isRunning()) {
                    geometryTimer.stop();
                }
            } else if (Frame.NORMAL != oldState && Frame.NORMAL == newState) {
                WindowGeometry restoredBounds = new WindowGeometry(getX(), getY(), getWidth(), getHeight());
                if (!isScreenSized(restoredBounds)) {
                    geometry = restoredBounds;
                }
                Log.debug("Returned to normal: " + geometry);
            }

            trackedState = newState;
        });

        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentMoved(final ComponentEvent e) {
                updateGeometry();
            }

            @Override
            public void componentResized(final ComponentEvent e) {
                updateGeometry();
            }
        });
    }

    private void updateGeometry() {
        if (!geometryInitialized || Frame.NORMAL != trackedState || looksMaximized()) {
            return;
        }

        if (0 == getX() && 0 == getY() && getWidth() <= 0) {
            return;
        }

        // Only record as a pending candidate; promotion happens later in
        // persistPreferences(), and only if the state is still normal.
        candidateGeometry = new WindowGeometry(getX(), getY(), getWidth(), getHeight());
        Log.debug("Updated candidate geometry: " + candidateGeometry);

        geometryTimer.restart();
    }

    private void persistPreferences() {
        // Give up on any candidate if the state has changed meanwhile.
        if (Frame.NORMAL != trackedState) {
            candidateGeometry = null;
            Log.debug("Skipping geometry update: state=" + trackedState);
            // Still persist the last trusted geometry + current state.
            if (null != geometry) {
                prefStore.saveWindowPersistence(new WindowPersistence(geometry, trackedState));
            }
            return;
        }

        if (null != candidateGeometry && !isScreenSized(candidateGeometry)) {
            geometry = candidateGeometry;
            candidateGeometry = null;
            Log.debug("Promoted candidate geometry: " + geometry);
        } else {
            candidateGeometry = null;
        }

        if (null == geometry) {
            return;
        }

        Log.debug("Persisting: " + geometry + " - " + trackedState);
        prefStore.saveWindowPersistence(new WindowPersistence(geometry, trackedState));
    }

    private void flushPreferences() {
        if (null != geometryTimer && geometryTimer.isRunning()) {
            geometryTimer.stop();
        }
        persistPreferences();
    }

    private boolean looksMaximized() {
        var gc = getGraphicsConfiguration();

        if (null == gc) {
            return false;
        }

        var screen = gc.getBounds();

        return getWidth() >= screen.width - MAXIMIZATION_THRESHOLD && getHeight() >= screen.height - MAXIMIZATION_THRESHOLD;
    }

    private boolean isScreenSized(final WindowGeometry g) {
        var gc = getGraphicsConfiguration();

        if (null == gc) {
            return false;
        }

        var screen = gc.getBounds();

        return g.w() >= screen.width - MAXIMIZATION_THRESHOLD || g.h() >= screen.height - MAXIMIZATION_THRESHOLD;
    }

    private static WindowGeometry clampToMinimum(final WindowGeometry g) {
        return new WindowGeometry(
                g.x(),
                g.y(),
                Math.max(g.w(), MIN_WIDTH),
                Math.max(g.h(), MIN_HEIGHT)
        );
    }

    private static boolean isOnScreen(final WindowGeometry g) {
        var env = GraphicsEnvironment.getLocalGraphicsEnvironment();
        var windowBounds = new Rectangle(g.x(), g.y(), g.w(), g.h());

        for (var device : env.getScreenDevices()) {
            var screenBounds = device.getDefaultConfiguration().getBounds();
            if (screenBounds.intersects(windowBounds)) {
                return true;
            }
        }
        return false;
    }

    private static WindowGeometry fitToScreen(final WindowGeometry g) {
        var env = GraphicsEnvironment.getLocalGraphicsEnvironment();
        var windowBounds = new Rectangle(g.x(), g.y(), g.w(), g.h());

        GraphicsDevice bestDevice = null;
        Rectangle bestIntersection = new Rectangle();
        for (var device : env.getScreenDevices()) {
            var screenBounds = device.getDefaultConfiguration().getBounds();
            var intersection = screenBounds.intersection(windowBounds);
            if (intersection.width * intersection.height > bestIntersection.width * bestIntersection.height) {
                bestIntersection = intersection;
                bestDevice = device;
            }
        }

        if (null == bestDevice) {
            return g;
        }

        var config = bestDevice.getDefaultConfiguration();
        var screen = config.getBounds();
        var insets = Toolkit.getDefaultToolkit().getScreenInsets(config);

        int usableX = screen.x + insets.left;
        int usableY = screen.y + insets.top;
        int usableW = screen.width - insets.left - insets.right;
        int usableH = screen.height - insets.top - insets.bottom;

        int w = Math.min(g.w(), Math.max(MIN_WIDTH, usableW));
        int h = Math.min(g.h(), Math.max(MIN_HEIGHT, usableH));

        int x = g.x();
        int y = g.y();

        if (x + w > usableX + usableW) {
            x = usableX + usableW - w;
        }
        if (x < usableX) {
            x = usableX;
        }
        if (y + h > usableY + usableH) {
            y = usableY + usableH - h;
        }
        if (y < usableY) {
            y = usableY;
        }

        return new WindowGeometry(x, y, w, h);
    }

    private void initComponents() {
        setLayout(new BorderLayout());
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setTitle(i18n.getMessage("app.title"));
        setIconImage(iconManager.getAppIcon().getImage());
        setMinimumSize(new Dimension(MIN_WIDTH, MIN_HEIGHT));

        var menuBar = new JMenuBar();
        var menus = new ArrayList<MenuContributor>();
        menuContributors.forEach(menus::add);
        menus.sort(Comparator.comparingInt(MenuContributor::order));
        menus.forEach(m -> m.contribute(menuBar));
        setJMenuBar(menuBar);

        var toolBarPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 5));
        var tools = new ArrayList<ToolbarContributor>();
        toolBarContributors.forEach(tools::add);
        tools.sort(Comparator.comparingInt(ToolbarContributor::order));
        tools.forEach(t -> {
            var bar = new JToolBar();
            t.contribute(bar);
            if (0 < bar.getComponentCount()) {
                bar.setFloatable(true);
                toolBarPanel.add(bar);
            }
        });
        if (0 < toolBarPanel.getComponentCount()) {
            add(toolBarPanel, BorderLayout.NORTH);
        }

        // we're only expecting one, right now
        var content = contentContributors.stream()
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Expected exactly one content contributor, but none were found"));

        if (contentContributors.stream().skip(1).findFirst().isPresent()) {
            Log.warn("Multiple content contributors found, only the first will be used.");
        }

        var contentPanel = new JPanel(new BorderLayout());
        content.contribute(contentPanel);
        add(contentPanel, BorderLayout.CENTER);
    }

}
