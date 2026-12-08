package io.github.tissyboxc.adtmanagement.client;

import io.wispforest.owo.ui.container.ScrollContainer;
import io.wispforest.owo.ui.core.Component;
import io.wispforest.owo.ui.core.Size;
import io.wispforest.owo.ui.core.Sizing;

/**
 * Vertical scroll container whose logical offset can be captured and restored
 * immediately and kept stable across synchronous child rebuilds.
 *
 * <p>Rebuilding children inside a {@link ScrollContainer} can shrink
 * {@code maxScroll}. OWO's {@code FlowLayout.child()} and
 * {@code clearChildren()} call {@code updateLayout()} synchronously, so the
 * base layout clamps the old offset to the new maximum on every intermediate
 * step. A one-shot restore therefore has to survive those synchronous layouts:
 * {@link #preserveDuringRebuild(double)} installs a sticky target that
 * {@link #layout(Size)} re-applies, and {@link #finishPreserve()} releases it
 * after the rebuild. Explicit top requests replace both the current offset and
 * the pending target, so they always win.</p>
 */
public class AdtScrollContainer<C extends Component> extends ScrollContainer<C> {
    private double pendingOffset;
    private boolean hasPendingOffset;
    private double stickyOffset;
    private boolean stickyTarget;
    /**
     * The offset the user last selected. OWO clamps {@code scrollOffset} every
     * time the content is laid out, so an editor/tree rebuild that temporarily
     * removes children (or replaces a short sub-list) would silently reset the
     * viewport to the top. Keeping the requested offset separate lets a later
     * layout in the same rebuild restore it once the content is tall enough
     * again.
     */
    private double anchorOffset;

    public AdtScrollContainer(Sizing width, Sizing height, C child) {
        super(ScrollContainer.ScrollDirection.VERTICAL, width, height, child);
    }

    public double offset() {
        return this.scrollOffset;
    }

    public void restoreAfterLayout(double offset) {
        this.pendingOffset = offset;
        this.hasPendingOffset = true;
        this.anchorOffset = offset;
        this.applyOffset(offset);
    }

    public void scrollToTopAfterLayout() {
        this.restoreAfterLayout(0.0);
    }

    /**
     * Keeps the viewport at {@code offset} while children are removed and added
     * back. OWO's {@code FlowLayout.child()} / {@code clearChildren()} trigger a
     * synchronous {@code updateLayout()}, so a one-shot pending offset is applied
     * only after the rebuild and every intermediate layout would clamp the old
     * offset to the new (often zero) maximum. A sticky target is re-applied after
     * every layout call until {@link #finishPreserve()} releases it.
     */
    public void preserveDuringRebuild(double offset) {
        this.stickyOffset = offset;
        this.stickyTarget = true;
        this.hasPendingOffset = false;
        this.anchorOffset = offset;
        this.applyOffset(offset);
    }

    public void finishPreserve() {
        if (this.stickyTarget) {
            this.applyOffset(this.stickyOffset);
            this.stickyTarget = false;
        }
    }

    private void applyOffset(double offset) {
        this.scrollOffset = clampOffset(offset);
        this.currentScrollPosition = this.scrollOffset;
    }

    private double clampOffset(double offset) {
        return Math.max(0.0, Math.min(offset, this.maxScroll + 0.5D));
    }

    @Override
    protected void scrollBy(double offset, boolean instant, boolean showScrollbar) {
        super.scrollBy(offset, instant, showScrollbar);
        // Mouse wheel, scrollbar dragging and keyboard paging all arrive here.
        // Only an explicit user scroll may replace the stable anchor.
        this.anchorOffset = this.scrollOffset;
    }

    @Override
    public void layout(Size size) {
        super.layout(size);
        double target = this.stickyTarget ? this.stickyOffset : this.anchorOffset;
        if (this.hasPendingOffset) {
            target = this.pendingOffset;
            this.hasPendingOffset = false;
        }
        this.scrollOffset = clampOffset(target);
        this.currentScrollPosition = this.scrollOffset;
    }
}
