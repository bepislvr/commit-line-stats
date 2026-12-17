package dev.commitlinestats;

import com.intellij.openapi.diagnostic.ControlFlowException;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.vcs.changes.Change;
import com.intellij.ui.JBColor;
import com.intellij.ui.SimpleColoredComponent;
import com.intellij.ui.SimpleTextAttributes;

import javax.swing.JTree;
import javax.swing.tree.DefaultMutableTreeNode;
import javax.swing.tree.TreeCellRenderer;
import java.awt.Component;
import java.awt.Container;

/** Lets IntelliJ draw the row as usual, then adds "+12 ~3 −4" after a file's name. */
public final class LineStatsRenderer implements TreeCellRenderer {
    private static final Logger LOG = Logger.getInstance(LineStatsRenderer.class);

    // Change the colours here if you like (first value: light theme, second: dark theme).
    private static final SimpleTextAttributes ADDED =
            new SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, new JBColor(0x3A9A4A, 0x5FB865));
    private static final SimpleTextAttributes MODIFIED =
            new SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, new JBColor(0x3574F0, 0x548AF7));
    private static final SimpleTextAttributes DELETED =
            new SimpleTextAttributes(SimpleTextAttributes.STYLE_PLAIN, new JBColor(0xD04848, 0xE06C6C));

    private final TreeCellRenderer delegate;

    public LineStatsRenderer(TreeCellRenderer delegate) {
        this.delegate = delegate;
    }

    public TreeCellRenderer getDelegate() {
        return delegate;
    }

    @Override
    public Component getTreeCellRendererComponent(JTree tree, Object value, boolean selected, boolean expanded,
                                                  boolean leaf, int row, boolean hasFocus) {
        Component component = delegate.getTreeCellRendererComponent(tree, value, selected, expanded, leaf, row, hasFocus);
        try {
            if (!(value instanceof DefaultMutableTreeNode node) || !(node.getUserObject() instanceof Change change)) {
                return component;
            }
            LineStatsCache.Stats stats = LineStatsCache.getInstance().get(change);
            if (stats == null || stats.isEmpty()) return component;
            SimpleColoredComponent text = findText(component);
            if (text == null) return component;

            text.append("  ");
            if (stats.added() > 0) text.append("+" + stats.added() + " ", ADDED);
            if (stats.modified() > 0) text.append("~" + stats.modified() + " ", MODIFIED);
            if (stats.deleted() > 0) text.append("−" + stats.deleted(), DELETED);
        }
        catch (Throwable e) {
            if (e instanceof ControlFlowException) throw e;
            LOG.debug(e);
        }
        return component;
    }

    private static SimpleColoredComponent findText(Component component) {
        if (component instanceof SimpleColoredComponent text) return text;
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                SimpleColoredComponent found = findText(child);
                if (found != null) return found;
            }
        }
        return null;
    }
}
