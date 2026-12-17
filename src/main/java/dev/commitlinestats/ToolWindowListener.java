package dev.commitlinestats;

import com.intellij.openapi.project.Project;
import com.intellij.openapi.wm.ToolWindow;
import com.intellij.openapi.wm.ToolWindowManager;
import com.intellij.openapi.wm.ex.ToolWindowManagerListener;
import org.jetbrains.annotations.NotNull;

/** Starts the installer as soon as any tool window (e.g. Commit) is shown or changes state. */
public final class ToolWindowListener implements ToolWindowManagerListener {
    private final Project project;

    public ToolWindowListener(@NotNull Project project) {
        this.project = project;
    }

    @Override
    public void stateChanged(@NotNull ToolWindowManager toolWindowManager) {
        start();
    }

    @Override
    public void toolWindowShown(@NotNull ToolWindow toolWindow) {
        start();
    }

    private void start() {
        if (!project.isDisposed()) {
            project.getService(LineStatsInstaller.class).start();
        }
    }
}
