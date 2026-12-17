package dev.commitlinestats;

import com.intellij.diff.comparison.ComparisonManager;
import com.intellij.diff.comparison.ComparisonPolicy;
import com.intellij.diff.fragments.LineFragment;
import com.intellij.openapi.application.ApplicationManager;
import com.intellij.openapi.application.ReadAction;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.diagnostic.ControlFlowException;
import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.editor.Document;
import com.intellij.openapi.fileEditor.FileDocumentManager;
import com.intellij.openapi.fileEditor.impl.LoadTextUtil;
import com.intellij.openapi.progress.DumbProgressIndicator;
import com.intellij.openapi.util.text.StringUtil;
import com.intellij.openapi.vcs.FilePath;
import com.intellij.openapi.vcs.changes.BinaryContentRevision;
import com.intellij.openapi.vcs.changes.Change;
import com.intellij.openapi.vcs.changes.ContentRevision;
import com.intellij.openapi.vcs.history.VcsRevisionNumber;
import com.intellij.openapi.vfs.VirtualFile;
import com.intellij.util.concurrency.AppExecutorUtil;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.atomic.AtomicBoolean;

/** Works out line counts in the background and remembers them until the file changes again. */
@Service(Service.Level.APP)
public final class LineStatsCache {
    private static final Logger LOG = Logger.getInstance(LineStatsCache.class);
    private static final int MAX_CHARS = 3_000_000;

    public record Stats(int added, int modified, int deleted) {
        static final Stats EMPTY = new Stats(0, 0, 0);

        boolean isEmpty() {
            return added == 0 && modified == 0 && deleted == 0;
        }
    }

    private final Map<String, Stats> byKey = new ConcurrentHashMap<>();
    private final Map<String, Stats> latestByPath = new ConcurrentHashMap<>();
    private final Set<String> pending = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean dirty = new AtomicBoolean();
    private final ExecutorService executor =
            AppExecutorUtil.createBoundedApplicationPoolExecutor("Commit Line Stats", 2);

    public static LineStatsCache getInstance() {
        return ApplicationManager.getApplication().getService(LineStatsCache.class);
    }

    /** True once if new results arrived since the last call. */
    boolean consumeDirty() {
        return dirty.getAndSet(false);
    }

    /** Returns the counts if known (or the previous counts while new ones are worked out), else null. */
    Stats get(Change change) {
        ContentRevision any = change.getAfterRevision() != null ? change.getAfterRevision() : change.getBeforeRevision();
        if (any == null) return null;
        String path = any.getFile().getPath();
        String key = keyOf(change, path);

        Stats known = byKey.get(key);
        if (known != null) return known;

        if (pending.add(key)) {
            executor.execute(() -> {
                Stats result = Stats.EMPTY;
                try {
                    result = compute(change);
                }
                catch (Throwable e) {
                    if (!(e instanceof ControlFlowException)) LOG.debug("Could not count lines for " + path, e);
                }
                finally {
                    if (byKey.size() > 5000) byKey.clear();
                    byKey.put(key, result);
                    latestByPath.put(path, result);
                    pending.remove(key);
                    dirty.set(true);
                }
            });
        }
        return latestByPath.get(path);
    }

    private static String keyOf(Change change, String path) {
        ContentRevision before = change.getBeforeRevision();
        ContentRevision after = change.getAfterRevision();
        String beforeKey = before == null ? "-" : before.getRevisionNumber().asString();
        String afterKey;
        if (after == null) {
            afterKey = "-";
        }
        else if (isWorkingCopy(after)) {
            afterKey = "local:" + currentStamp(after.getFile());
        }
        else {
            afterKey = after.getRevisionNumber().asString();
        }
        return path + "|" + beforeKey + "|" + afterKey;
    }

    /** The "after" side of an uncommitted change is the file on disk / in the editor. */
    private static boolean isWorkingCopy(ContentRevision revision) {
        VcsRevisionNumber number = revision.getRevisionNumber();
        return number == VcsRevisionNumber.NULL || StringUtil.isEmpty(number.asString());
    }

    private static long currentStamp(FilePath file) {
        VirtualFile vf = file.getVirtualFile();
        if (vf == null) return -1;
        Document document = FileDocumentManager.getInstance().getCachedDocument(vf);
        return document != null ? document.getModificationStamp() : vf.getModificationStamp();
    }

    private static Stats compute(Change change) throws Exception {
        ContentRevision before = change.getBeforeRevision();
        ContentRevision after = change.getAfterRevision();
        if (before instanceof BinaryContentRevision || after instanceof BinaryContentRevision) return Stats.EMPTY;
        FilePath file = after != null ? after.getFile() : before.getFile();
        if (file.getFileType().isBinary()) return Stats.EMPTY;

        String beforeText = before == null ? null : load(before);
        String afterText = after == null ? null : load(after);
        if ((before != null && beforeText == null) || (after != null && afterText == null)) return Stats.EMPTY;

        if (beforeText == null) return new Stats(lineCount(afterText), 0, 0);   // new file
        if (afterText == null) return new Stats(0, 0, lineCount(beforeText));   // deleted file

        List<LineFragment> fragments = ComparisonManager.getInstance()
                .compareLines(beforeText, afterText, ComparisonPolicy.DEFAULT, DumbProgressIndicator.INSTANCE);
        int added = 0, modified = 0, deleted = 0;
        for (LineFragment f : fragments) {
            int oldLines = f.getEndLine1() - f.getStartLine1();
            int newLines = f.getEndLine2() - f.getStartLine2();
            int changed = Math.min(oldLines, newLines);
            modified += changed;
            added += newLines - changed;
            deleted += oldLines - changed;
        }
        return new Stats(added, modified, deleted);
    }

    private static String load(ContentRevision revision) throws Exception {
        String text = isWorkingCopy(revision) ? loadWorkingCopy(revision.getFile()) : null;
        // Never call getContent() inside a read action: for working-copy revisions Git may take its own
        // repository lock, which deadlocks against a pending write action while Git is initialising.
        if (text == null) text = revision.getContent();
        if (text == null || text.length() > MAX_CHARS) return null;
        return StringUtil.convertLineSeparators(text);
    }

    /** Reads the editor's (possibly unsaved) text or the file on disk; touches only the document/VFS, not VCS. */
    private static String loadWorkingCopy(FilePath file) {
        VirtualFile vf = file.getVirtualFile();
        if (vf == null || !vf.isValid() || vf.isDirectory()) return null;
        if (vf.getLength() > MAX_CHARS) return null;
        return ReadAction.compute(() -> {
            if (!vf.isValid()) return null;
            Document document = FileDocumentManager.getInstance().getCachedDocument(vf);
            if (document != null) return document.getText();
            return LoadTextUtil.loadText(vf).toString();
        });
    }

    private static int lineCount(String text) {
        if (text.isEmpty()) return 0;
        return StringUtil.countNewLines(text) + (text.endsWith("\n") ? 0 : 1);
    }
}
