package dev.commitlinestats;

import com.intellij.openapi.Disposable;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.util.ui.tree.TreeUtil;
import org.jetbrains.annotations.NotNull;

import javax.swing.JTree;
import javax.swing.Timer;
import javax.swing.tree.TreeCellRenderer;
import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Finds IntelliJ's change trees (Commit tool window, Git log changes, ...) and wraps their
 * cell renderer with {@link LineStatsRenderer}. Also repaints them when new counts are ready.
 */
@Service(Service.Level.PROJECT)
public final class LineStatsInstaller implements Disposable {
    private static final String CHANGES_TREE_CLASS = "com.intellij.openapi.vcs.changes.ui.ChangesTree";

    private final Project project;
    private final Set<JTree> trees = Collections.newSetFromMap(new WeakHashMap<>());
    private Timer timer;
    private int tick;

    public LineStatsInstaller(@NotNull Project project) {
        this.project = project;
    }

    /** Must be called on the UI thread. Safe to call repeatedly. */
    public void start() {
        if (timer != null || project.isDisposed()) return;
        timer = new Timer(400, e -> onTick());
        timer.start();
        scan();
    }

    private void onTick() {
        if (project.isDisposed()) return;
        if (tick++ % 4 == 0) scan();
        LineStatsCache cache = LineStatsCache.getInstance();
        if (cache.consumeDirty()) {
            for (JTree tree : new ArrayList<>(trees)) {
                if (tree.isShowing()) TreeUtil.invalidateCacheAndRepaint(tree.getUI());
            }
        }
    }

    private void scan() {
        ToolWindowManager manager = ToolWindowManager.getInstance(project);
        for (String id : manager.getToolWindowIds()) {
            ToolWindow toolWindow = manager.getToolWindow(id);
            if (toolWindow == null || !toolWindow.isVisible()) continue;
            walk(toolWindow.getComponent());
        }
    }

    private void walk(Component component) {
        if (component instanceof JTree tree && isChangesTree(tree)) wrap(tree);
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) walk(child);
        }
    }

    private static boolean isChangesTree(JTree tree) {
        for (Class<?> c = tree.getClass(); c != null; c = c.getSuperclass()) {
            if (CHANGES_TREE_CLASS.equals(c.getName())) return true;
        }
        return false;
    }

    private void wrap(JTree tree) {
        TreeCellRenderer renderer = tree.getCellRenderer();
        if (renderer == null || renderer instanceof LineStatsRenderer) return;
        tree.setCellRenderer(new LineStatsRenderer(renderer));
        trees.add(tree);
    }

    @Override
    public void dispose() {
        if (timer != null) timer.stop();
        // Put the original renderers back (matters when the plugin is unloaded without a restart).
        for (JTree tree : new ArrayList<>(trees)) {
            if (tree.getCellRenderer() instanceof LineStatsRenderer wrapper) {
                tree.setCellRenderer(wrapper.getDelegate());
            }
        }
        trees.clear();
    }
}
