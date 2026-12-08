package io.github.tissyboxc.adtmanagement.client;

import com.google.gson.JsonObject;
import com.google.gson.Gson;
import io.github.tissyboxc.adtmanagement.gui.GuiText;
import io.github.tissyboxc.adtmanagement.gui.TemplateDraft;
import io.github.tissyboxc.adtmanagement.net.ActionRequestPayload;
import io.github.tissyboxc.adtmanagement.net.ActionResultPayload;
import io.github.tissyboxc.adtmanagement.net.DetailRequestPayload;
import io.github.tissyboxc.adtmanagement.net.DetailResponsePayload;
import io.github.tissyboxc.adtmanagement.net.GuiAction;
import io.github.tissyboxc.adtmanagement.net.GuiField;
import io.github.tissyboxc.adtmanagement.net.GuiOption;
import io.github.tissyboxc.adtmanagement.net.GuiRow;
import io.github.tissyboxc.adtmanagement.net.GuiView;
import io.github.tissyboxc.adtmanagement.net.OptionKind;
import io.github.tissyboxc.adtmanagement.net.OptionResponsePayload;
import io.github.tissyboxc.adtmanagement.net.PageRequestPayload;
import io.github.tissyboxc.adtmanagement.net.PageResponsePayload;
import io.github.tissyboxc.adtmanagement.template.LayeredGeneration;
import io.wispforest.owo.ui.base.BaseOwoScreen;
import io.wispforest.owo.ui.component.ButtonComponent;
import io.wispforest.owo.ui.component.CheckboxComponent;
import io.wispforest.owo.ui.component.Components;
import io.wispforest.owo.ui.component.DropdownComponent;
import io.wispforest.owo.ui.component.LabelComponent;
import io.wispforest.owo.ui.component.TextBoxComponent;
import io.wispforest.owo.ui.container.Containers;
import io.wispforest.owo.ui.container.FlowLayout;
import io.wispforest.owo.ui.container.ScrollContainer;
import io.wispforest.owo.ui.core.Color;
import io.wispforest.owo.ui.core.Insets;
import io.wispforest.owo.ui.core.OwoUIAdapter;
import io.wispforest.owo.ui.core.Positioning;
import io.wispforest.owo.ui.core.Sizing;
import io.wispforest.owo.ui.core.Surface;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.NotNull;
import org.lwjgl.glfw.GLFW;

/**
 * OWO-based management dashboard. All mutations are still server-authoritative
 * and are sent as typed actions; this screen never writes files or registries.
 */
public final class AdtManagementScreen extends BaseOwoScreen<FlowLayout> {
    private static final int BG = 0xF20E1116;
    private static final int PANEL = 0xFF161B22;
    private static final int CARD = 0xFF1F2630;
    private static final int BORDER = 0xFF30363D;
    private static final int ACCENT = 0xFF59A7FF;
    private static final int TEXT = 0xFFE6EDF3;
    private static final int MUTED = 0xFF8B949E;
    private static final int DANGER = 0xFFFF7B72;
    private static final int MAX_FILL_LAYERS = 64;
    private static final Gson GSON = new Gson();

    private final GuiView initialView;
    private final boolean canWrite;
    private final Map<GuiView, ButtonComponent> navButtons = new EnumMap<>(GuiView.class);
    private final Map<String, Long> confirmations = new LinkedHashMap<>();
    private final int requestBase = (int) (System.nanoTime() & 0x3FFFFFFF);

    private GuiView view;
    private String query = "";
    private String filter = "all";
    private String filterNamespace = "";
    private String filterCategory = "";
    private int page;
    private int total;
    private int requestCounter;
    private int pendingPageRequest;
    private int pendingDetailRequest;
    private int lastRenderedPage = -1;
    private boolean resetListScrollPending = true;
    private boolean loading;
    private long requestSentAt;
    private Component status = Component.translatable("gui.adtmanagement.status.connecting");
    private String detailTarget = "";
    private String detailSubtitle = "";
    private List<GuiField> detailFields = List.of();
    private boolean narrow;
    private boolean compact;
    private int listTextWidth = 250;

    private TemplateForm templateForm;
    private RuleForm ruleForm;
    private Picker picker;
    private int pickerSerial;
    private FlowLayout pickerResults;
    private LabelComponent pickerStatus;
    private LabelComponent pickerPageLabel;
    private TextBoxComponent pickerSearch;

    private FlowLayout sidebar;
    private FlowLayout main;
    private FlowLayout root;
    private FlowLayout modalPanel;
    private FlowLayout header;
    private FlowLayout registryFilterBar;
    private List<GuiOption> registryOptions = List.of();
    private int categoryChipPage;
    private int modChipPage;
    private FlowLayout body;
    private FlowLayout listCard;
    private FlowLayout listContent;
    private FlowLayout detailCard;
    private FlowLayout detailContent;
    private FlowLayout footer;
    private AdtScrollContainer<FlowLayout> listScroll;
    private AdtScrollContainer<FlowLayout> detailScroll;
    private TextBoxComponent search;
    private LabelComponent titleLabel;
    private LabelComponent subtitleLabel;
    private LabelComponent pageLabel;
    private LabelComponent statusLabel;

    public AdtManagementScreen(String initialView, boolean canWrite) {
        super(Component.translatable("gui.adtmanagement.title"));
        this.initialView = GuiView.parse(initialView);
        this.view = this.initialView;
        this.canWrite = canWrite;
    }

    @Override
    protected @NotNull OwoUIAdapter<FlowLayout> createAdapter() {
        return OwoUIAdapter.create(this, Containers::horizontalFlow);
    }

    @Override
    protected void build(FlowLayout root) {
        this.root = root;
        root.surface(Surface.flat(BG));

        // Logical canvas, not physical pixels: GUI scale 2 on a 854x480 window
        // leaves only 427x240 logical units, so the layout must adapt or the
        // detail pane is pushed off-screen.
        int logicalWidth = Math.max(320, this.width);
        int logicalHeight = Math.max(180, this.height);
        narrow = logicalWidth < 660;
        compact = logicalHeight < 320;

        int sidebarWidth = narrow ? (compact ? 104 : 124) : 190;
        sidebar = Containers.verticalFlow(Sizing.fixed(sidebarWidth), Sizing.fill(100));
        sidebar.surface(Surface.flat(PANEL));
        sidebar.padding(Insets.of(narrow ? 8 : 14));
        sidebar.gap(compact ? 3 : 6);
        buildSidebar();

        // `fill(100)` means 100% of the whole canvas, not of the space left by
        // the sidebar, so `main` used to span sidebar..canvas and clip its
        // right-hand column. `expand(100)` takes the remaining width instead.
        main = Containers.verticalFlow(Sizing.expand(100), Sizing.fill(100));
        main.surface(Surface.flat(BG));
        main.padding(Insets.of(narrow ? 8 : 14));
        main.gap(narrow ? 6 : 10);

        // Two rows so the toolbar can never overflow the canvas: title row,
        // then the search/toolbar row. A single horizontal row clipped the
        // controls as soon as the logical width dropped below ~660 units.
        // Content-sized: the registry view adds a facet row, which must not be
        // clipped by a fixed header height.
        header = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        header.gap(4);
        header.padding(Insets.of(0, 4, 0, 0));
        FlowLayout heading = Containers.verticalFlow(Sizing.expand(100), Sizing.content());
        heading.gap(2);
        titleLabel = Components.label(viewLabel(this.view)).color(Color.ofArgb(TEXT));
        subtitleLabel = Components.label(tr("panel.subtitle")).color(Color.ofArgb(MUTED));
        heading.child(titleLabel);
        if (!compact) {
            heading.child(subtitleLabel);
        }

        FlowLayout titleRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(20));
        titleRow.gap(8);
        titleRow.child(heading);
        header.child(titleRow);

        search = Components.textBox(Sizing.expand(100));
        search.setHint(tr("search.hint"));
        search.setMaxLength(128);
        search.onChanged().subscribe(value -> query = value);

        FlowLayout toolRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(22));
        toolRow.gap(6);
        toolRow.child(owo(search).sizing(Sizing.expand(100), Sizing.fixed(22)));
        toolRow.child(button(tr("button.search"), this::searchNow)
                .sizing(Sizing.fixed(narrow ? 40 : 52), Sizing.fixed(22)));
        toolRow.child(button(tr("button.refresh"), () -> refresh(true))
                .sizing(Sizing.fixed(narrow ? 40 : 52), Sizing.fixed(22)));
        if (canWrite) {
            toolRow.child(button(tr(narrow ? "button.scan" : "button.scan_all"), this::triggerScan)
                    .sizing(Sizing.fixed(narrow ? 44 : 76), Sizing.fixed(22)));
        }
        header.child(toolRow);

        registryFilterBar = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        registryFilterBar.gap(2);
        header.child(registryFilterBar);

        // Narrow canvases stack list over detail; wide canvases use two columns.
        body = narrow
                ? Containers.verticalFlow(Sizing.fill(100), Sizing.expand(100))
                : Containers.horizontalFlow(Sizing.fill(100), Sizing.expand(100));
        body.gap(narrow ? 6 : 10);
        listCard = card(narrow ? Sizing.fill(100) : Sizing.expand(56), narrow ? Sizing.expand(52) : Sizing.fill(100));
        listContent = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        listContent.gap(narrow ? 4 : 6);
        listScroll = new AdtScrollContainer<>(Sizing.fill(100), Sizing.fill(100), listContent);
        listScroll.scrollbar(ScrollContainer.Scrollbar.flat(Color.ofArgb(0xA059A7FF)));
        listCard.child(owo(listScroll).sizing(Sizing.fill(100), Sizing.fill(100)));

        detailCard = card(narrow ? Sizing.fill(100) : Sizing.expand(44), narrow ? Sizing.expand(48) : Sizing.fill(100));
        detailContent = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        detailContent.gap(5);
        detailScroll = new AdtScrollContainer<>(Sizing.fill(100), Sizing.fill(100), detailContent);
        detailScroll.scrollbar(ScrollContainer.Scrollbar.flat(Color.ofArgb(0xA059A7FF)));
        detailCard.child(owo(detailScroll).sizing(Sizing.fill(100), Sizing.fill(100)));
        body.child(listCard);
        body.child(detailCard);

        footer = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(compact ? 20 : 28));
        footer.gap(6);
        statusLabel = Components.label(status).color(Color.ofArgb(MUTED));
        pageLabel = Components.label(tr("page.first")).color(Color.ofArgb(MUTED));
        footer.child(statusLabel.sizing(Sizing.expand(100), Sizing.fixed(compact ? 16 : 20)));
        if (!narrow) {
            footer.child(pageLabel);
        }
        footer.child(button(narrow ? Component.literal("◀") : tr("button.previous"), () -> changePage(-1))
                .sizing(Sizing.fixed(narrow ? 26 : 52), Sizing.fixed(compact ? 16 : 20)));
        footer.child(button(narrow ? Component.literal("▶") : tr("button.next"), () -> changePage(1))
                .sizing(Sizing.fixed(narrow ? 26 : 52), Sizing.fixed(compact ? 16 : 20)));

        main.child(header);
        main.child(body);
        main.child(footer);
        root.child(sidebar);
        root.child(main);

        listTextWidth = Math.max(90, (narrow ? logicalWidth - sidebarWidth : (int) (logicalWidth * 0.5)) - 90);
        applyView(initialView);
        refresh();
    }

    private void buildSidebar() {
        sidebar.child(Components.label(tr("brand"))
                .color(Color.ofArgb(ACCENT)).shadow(false));
        if (!compact) {
            sidebar.child(Components.label(Component.translatable("gui.adtmanagement.subtitle"))
                    .color(Color.ofArgb(MUTED)));
            sidebar.child(Components.label(Component.literal("")));
        }
        for (GuiView value : GuiView.values()) {
            ButtonComponent nav = buttonComponent(viewLabel(value), () -> {
                applyView(value);
                refresh();
            });
            owo(nav).sizing(Sizing.fill(100), Sizing.fixed(compact ? 20 : 25));
            nav.renderer(ButtonComponent.Renderer.flat(0x00000000, 0x3359A7FF, 0x11000000));
            navButtons.put(value, nav);
            sidebar.child(owo(nav));
        }
        if (!compact) {
            sidebar.child(Components.label(Component.literal("\n")));
            sidebar.child(Components.label(tr(canWrite
                            ? "permission.write"
                            : "permission.read"))
                    .color(Color.ofArgb(canWrite ? 0xFF7EE787 : MUTED)));
            sidebar.child(Components.label(Component.translatable("gui.adtmanagement.footer"))
                    .color(Color.ofArgb(0xFF6E7681)));
        }
    }

    private FlowLayout card(Sizing width, Sizing height) {
        FlowLayout card = Containers.verticalFlow(width, height);
        card.surface(Surface.flat(CARD).and(Surface.outline(BORDER)));
        card.padding(Insets.of(10));
        card.gap(6);
        return card;
    }

    private io.wispforest.owo.ui.core.Component button(Component text, Runnable action) {
        return owo(buttonComponent(text, action));
    }

    private ButtonComponent buttonComponent(Component text, Runnable action) {
        return Components.button(text, ignored -> action.run())
                .renderer(ButtonComponent.Renderer.flat(0xFF2D333B, 0xFF3D4752, 0xFF1B2027))
                .textShadow(false);
    }

    /**
     * Opens a screen-space modal instead of appending the form to the detail
     * scroll pane. Relative 50/50 positioning keeps the card centred when the
     * game window is resized, and both dimensions are clamped to the logical
     * canvas so the form can never be mounted below the visible area.
     */
    private FlowLayout openModalPanel() {
        closeModal();
        int modalWidth = Math.max(180, Math.min(360, this.width - 24));
        int modalHeight = Math.max(140, Math.min(320, this.height - 24));
        FlowLayout panel = Containers.verticalFlow(
                Sizing.fixed(modalWidth),
                Sizing.fixed(modalHeight)
        );
        panel.surface(Surface.flat(PANEL).and(Surface.outline(ACCENT)));
        panel.padding(Insets.of(12));
        panel.gap(6);
        panel.positioning(Positioning.relative(50, 50));
        panel.zIndex(100);
        root.child(panel);
        modalPanel = panel;
        return panel;
    }

    private void closeModal() {
        if (modalPanel != null && root != null) {
            root.removeChild(modalPanel);
        }
        modalPanel = null;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (modalPanel != null && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            closeModal();
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER && search != null && search.isFocused()) {
            searchNow();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void applyView(GuiView value) {
        closeModal();
        view = value;
        page = 0;
        lastRenderedPage = -1;
        resetListScrollPending = true;
        filter = "all";
        filterNamespace = "";
        filterCategory = "";
        categoryChipPage = 0;
        modChipPage = 0;
        detailTarget = "";
        detailSubtitle = "";
        detailFields = List.of();
        templateForm = null;
        ruleForm = null;
        picker = null;
        OptionRequestController.clear();
        titleLabel.text(viewLabel(value));
        subtitleLabel.text(viewDescription(value));
        if (search != null) {
            search.text("");
            query = "";
        }
        navButtons.forEach((key, button) -> {
            boolean active = key == value;
            // OWO drops every input event for a component with active=false, so using
            // it to express "this is the current page" made every other nav button
            // dead. Selection is shown by the renderer colors only; all buttons stay
            // interactive.
            button.active(true);
            button.renderer(ButtonComponent.Renderer.flat(
                    active ? 0x3359A7FF : 0x00000000,
                    active ? 0x4459A7FF : 0x3359A7FF,
                    0x11000000
            ));
        });
        pageLabel.text(tr("page.first"));
        rebuildRegistryFilters();
        renderEmptyList(tr("status.loading_view", viewLabel(value)));
        renderEmptyDetail();
        renderViewShortcuts();
        scrollDetailToTop();
    }

    /**
     * Creation flows have no row to select first, so each editable view exposes
     * its entry points in the detail pane as soon as the view opens.
     */
    private void renderViewShortcuts() {
        if (!canWrite) {
            return;
        }
        switch (view) {
            case TEMPLATES -> {
                detailContent.clearChildren();
                detailContent.child(Components.label(tr("editor.template.title")).color(Color.ofArgb(TEXT)));
                detailContent.child(button(tr("button.blank_template"), this::showTemplateEditor)
                        .sizing(Sizing.fill(100), Sizing.fixed(23)));
                detailContent.child(button(tr("button.capture_current"), this::showCaptureEditor)
                        .sizing(Sizing.fill(100), Sizing.fixed(23)));
            }
            case DIMENSIONS -> {
                detailContent.clearChildren();
                detailContent.child(Components.label(tr("dimensions.hint"))
                        .color(Color.ofArgb(MUTED)).maxWidth(290));
            }
            default -> {
            }
        }
    }

    private void showCaptureEditor() {
        scrollDetailToTop();
        detailContent.clearChildren();
        detailContent.child(Components.label(tr("editor.capture.title"))
                .color(Color.ofArgb(TEXT)));
        detailContent.child(Components.label(tr("editor.capture.hint"))
                .color(Color.ofArgb(MUTED)).maxWidth(290));
        Map<String, TextBoxComponent> fields = new LinkedHashMap<>();
        addText(detailContent, fields, "id", "field.new_template_id", "adt:captured");
        detailContent.child(button(tr("button.capture"), () ->
                        sendAction(GuiAction.TEMPLATE_FROM_PLAYER, value(fields, "id"), new JsonObject()))
                .sizing(Sizing.fill(100), Sizing.fixed(23)));
        detailContent.child(button(tr("button.cancel"), this::renderEmptyDetail)
                .sizing(Sizing.fill(100), Sizing.fixed(22)));
        scrollDetailToTop();
    }

    private void refresh() {
        refresh(false);
    }

    private void refresh(boolean resetListScroll) {
        if (resetListScroll) {
            resetListScrollPending = true;
        }
        loading = true;
        requestSentAt = System.currentTimeMillis();
        setStatus(tr("status.loading"));
        pendingPageRequest = nextRequest();
        PacketDistributor.sendToServer(new PageRequestPayload(
                pendingPageRequest, view.id(), filter, query, page));
    }

    @Override
    public void tick() {
        super.tick();
        // A dropped packet must not leave the panel stuck on "loading" forever.
        if (loading && requestSentAt > 0L && System.currentTimeMillis() - requestSentAt > 10_000L) {
            loading = false;
            setStatus(tr("status.timeout"));
        }
        if (picker != null && picker.kind != null
                && System.currentTimeMillis() - picker.changedAt > 300L
                && !picker.query.equals(picker.lastRequestedQuery)) {
            requestPickerPage(0);
        }
    }

    private void searchNow() {
        page = 0;
        refresh(true);
    }

    private void changePage(int delta) {
        int next = Math.max(0, page + delta);
        if (next == page) {
            return;
        }
        page = next;
        refresh(true);
    }

    private void triggerScan() {
        if (!canWrite) {
            setStatus(tr("status.op_required"));
            return;
        }
        JsonObject data = new JsonObject();
        sendAction(GuiAction.SCAN, "", data);
    }

    public void acceptPage(PageResponsePayload payload) {
        if (payload.requestId() != pendingPageRequest) {
            return;
        }
        double previousListOffset = listScroll == null ? 0.0 : listScroll.offset();
        boolean keepListScroll = !resetListScrollPending && lastRenderedPage == payload.page();
        lastRenderedPage = payload.page();
        resetListScrollPending = false;
        loading = false;
        page = payload.page();
        total = payload.total();
        if ("registry".equals(payload.view())) {
            registryOptions = payload.options();
            rebuildRegistryFilters();
        }
        Component pageText = tr("page.with_total", page + 1, total);
        pageLabel.text(pageText);
        Component loaded = payload.rows().isEmpty() && total == 0
                ? tr("status.empty")
                : tr("status.loaded", payload.rows().size(), total);
        // The footer hides the page label on narrow canvases, so fold the page
        // number into the status text instead of dropping the information.
        setStatus(narrow
                ? Component.empty().append(loaded).append(Component.literal(" · ")).append(pageText)
                : loaded);
        renderRows(payload.rows());
        if (listScroll != null) {
            if (keepListScroll) {
                listScroll.restoreAfterLayout(previousListOffset);
            } else {
                listScroll.scrollToTopAfterLayout();
            }
        }
    }

    public void acceptDetail(DetailResponsePayload payload) {
        if (payload.requestId() != pendingDetailRequest) {
            return;
        }
        detailTarget = detailTarget == null ? "" : detailTarget;
        detailSubtitle = payload.subtitle();
        detailFields = payload.fields();
        renderDetail(payload.ok(), payload.title(), payload.subtitle(), payload.fields());
    }

    public void acceptAction(ActionResultPayload payload) {
        setStatus(Component.empty()
                .append(Component.literal(payload.ok() ? "✓ " : "✗ "))
                .append(GuiText.component(payload.message())));
        if (payload.refresh()) {
            refresh(true);
        }
    }

    private void renderRows(List<GuiRow> rows) {
        listContent.clearChildren();
        if (rows.isEmpty()) {
            listContent.child(emptyState(tr("status.empty_list")));
            return;
        }
        for (GuiRow row : rows) {
            FlowLayout card = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(compact ? 38 : 44));
            card.surface(Surface.flat(0xFF252C36).and(Surface.outline(0xFF30363D)));
            card.padding(Insets.of(compact ? 4 : 7, 7, 8, 6));
            card.gap(6);
            FlowLayout text = Containers.verticalFlow(Sizing.expand(100), Sizing.content());
            text.gap(1);
            text.child(Components.label(GuiText.component(row.title()))
                    .color(Color.ofArgb(TEXT)).maxWidth(listTextWidth));
            if (!compact) {
                text.child(Components.label(GuiText.component(row.subtitle()))
                        .color(Color.ofArgb(MUTED)).maxWidth(listTextWidth));
            }
            card.child(text);
            card.child(button(tr("button.details"), () -> requestDetail(row.id()))
                    .sizing(Sizing.fixed(46), Sizing.fixed(22)));
            listContent.child(card);
        }
    }

    private void renderEmptyList(Component text) {
        listContent.clearChildren();
        listContent.child(emptyState(text));
    }

    private io.wispforest.owo.ui.core.Component emptyState(Component text) {
        FlowLayout box = Containers.verticalFlow(Sizing.fill(100), Sizing.fixed(100));
        box.surface(Surface.flat(0x33252C36).and(Surface.outline(0xFF30363D)));
        box.padding(Insets.of(20));
        box.child(Components.label(text).color(Color.ofArgb(MUTED)));
        return owo(box);
    }

    private void requestDetail(String id) {
        pendingDetailRequest = nextRequest();
        detailTarget = id;
        detailSubtitle = "";
        detailContent.clearChildren();
        detailContent.child(Components.label(tr("detail.loading"))
                .color(Color.ofArgb(MUTED)));
        scrollDetailToTop();
        PacketDistributor.sendToServer(new DetailRequestPayload(pendingDetailRequest, view.id(), id));
    }

    private void renderEmptyDetail() {
        detailContent.clearChildren();
        detailContent.child(Components.label(tr("detail.select"))
                .color(Color.ofArgb(MUTED)));
        detailContent.child(Components.label(tr("detail.empty_hint"))
                .color(Color.ofArgb(0xFF6E7681)));
        scrollDetailToTop();
    }

    private void renderDetail(boolean ok, String title, String subtitle, List<GuiField> fields) {
        detailContent.clearChildren();
        detailContent.child(Components.label(ok ? GuiText.component(title) : tr("detail.failed"))
                .color(Color.ofArgb(ok ? TEXT : DANGER)).maxWidth(290));
        detailContent.child(Components.label(GuiText.component(subtitle == null ? "" : subtitle))
                .color(Color.ofArgb(MUTED)).maxWidth(290));
        detailContent.child(Components.label(Component.literal("")));
        for (GuiField field : fields) {
            FlowLayout line = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
            line.gap(0);
            line.child(Components.label(detailLabel(field.key()))
                    .color(Color.ofArgb(0xFF6E7681)));
            line.child(Components.label(GuiText.component(field.value()))
                    .color(Color.ofArgb(colorFor(field))).maxWidth(300));
            detailContent.child(line);
        }
        if (ok && !detailTarget.isBlank()) {
            addDetailActions();
        }
        scrollDetailToTop();
    }

    private double captureDetailOffset() {
        return detailScroll == null ? 0.0 : detailScroll.offset();
    }

    private void restoreDetailOffset(double offset) {
        if (detailScroll != null) {
            detailScroll.restoreAfterLayout(offset);
        }
    }

    private void scrollDetailToTop() {
        if (detailScroll != null) {
            detailScroll.scrollToTopAfterLayout();
        }
    }

    private void rebuildDetailPreservingScroll(Runnable rebuild) {
        double offset = captureDetailOffset();
        if (detailScroll != null) {
            detailScroll.preserveDuringRebuild(offset);
        }
        rebuild.run();
        if (detailScroll != null) {
            detailScroll.finishPreserve();
        }
    }

    private void rebuildDetailAtTop(Runnable rebuild) {
        scrollDetailToTop();
        rebuild.run();
        scrollDetailToTop();
    }

    /**
     * Detail keys are stable machine keys from the server; show their
     * localized caption when one exists and fall back to the raw key.
     */
    private static Component detailLabel(String key) {
        String translationKey = "gui.adtmanagement.detail." + key;
        String translated = Component.translatable(translationKey).getString();
        String text = translated.equals(translationKey) ? key : translated;
        return Component.literal(text.toUpperCase(Locale.ROOT));
    }

    private int colorFor(GuiField field) {
        return switch (field.status()) {
            case "accent" -> ACCENT;
            case "ok" -> 0xFF7EE787;
            case "warn" -> 0xFFE3B341;
            case "danger" -> DANGER;
            default -> TEXT;
        };
    }

    private void addDetailActions() {
        if (!canWrite) {
            detailContent.child(Components.label(tr("readonly.notice"))
                    .color(Color.ofArgb(MUTED)));
            return;
        }
        switch (view) {
            case TEMPLATES -> {
                detailContent.child(button(tr("button.validate_template"), () ->
                                sendAction(GuiAction.TEMPLATE_VALIDATE, detailTarget, new JsonObject()))
                        .sizing(Sizing.fill(100), Sizing.fixed(23)));
                detailContent.child(button(tr("button.create_dimension"), () -> showDimensionEditor(detailTarget))
                        .sizing(Sizing.fill(100), Sizing.fixed(23)));
                detailContent.child(button(tr("button.clone_template"), () -> showCloneTemplateEditor(detailTarget))
                        .sizing(Sizing.fill(100), Sizing.fixed(23)));
                detailContent.child(button(tr("button.delete_template"), () -> dangerous(GuiAction.TEMPLATE_DELETE, detailTarget,
                                new JsonObject()))
                        .sizing(Sizing.fill(100), Sizing.fixed(23)));
            }
            case DIMENSIONS -> {
                if (detailTarget != null && !detailTarget.isBlank()) {
                    boolean deleteAllowed = fieldBool("deleteAllowed");
                    detailContent.child(button(tr("button.teleport"), () -> sendAction(GuiAction.DIMENSION_TP, detailTarget,
                                    new JsonObject()))
                            .sizing(Sizing.fill(100), Sizing.fixed(23)));
                    if (deleteAllowed) {
                        detailContent.child(button(tr("button.purge"), () ->
                                        sendAction(GuiAction.DIMENSION_PURGE, detailTarget, new JsonObject()))
                                .sizing(Sizing.fill(100), Sizing.fixed(23)));
                        detailContent.child(button(tr("button.delete_dimension"), () -> dangerous(GuiAction.DIMENSION_DELETE, detailTarget,
                                        new JsonObject()))
                                .sizing(Sizing.fill(100), Sizing.fixed(23)));
                    } else {
                        detailContent.child(Components.label(tr("dimensions.builtin_readonly"))
                                .color(Color.ofArgb(MUTED)).maxWidth(290));
                    }
                }
            }
            case RULES -> detailContent.child(button(tr("button.edit_rule"), () -> showRuleEditor(detailTarget))
                    .sizing(Sizing.fill(100), Sizing.fixed(23)));
            case SCAN -> detailContent.child(button(tr("button.rescan"), this::triggerScan)
                    .sizing(Sizing.fill(100), Sizing.fixed(23)));
            default -> {
            }
        }
    }

    private void showLegacyTemplateEditor() {
        detailContent.clearChildren();
        detailContent.child(Components.label(tr("editor.template.title")).color(Color.ofArgb(TEXT)));
        detailContent.child(Components.label(tr("editor.template.hint"))
                .color(Color.ofArgb(MUTED)).maxWidth(290));

        Map<String, TextBoxComponent> fields = new LinkedHashMap<>();
        addText(detailContent, fields, "id", "field.template_id", "adt:my_dimension");
        addText(detailContent, fields, "displayName", "field.display_name",
                tr("default.display_name").getString());
        addText(detailContent, fields, "description", "field.description", "");
        addText(detailContent, fields, "dimensionType", "field.dimension_type", "minecraft:overworld");
        addText(detailContent, fields, "seed", "field.seed", "0");

        // World loader (chunk generator). VOID is the mod's built-in all-air generator;
        // it needs no noise settings, which the server also enforces.
        String[] generator = {"NOISE"};
        addChoice(detailContent, "field.generator",
                List.of("NOISE", "FLAT", "VOID"), "NOISE", value -> generator[0] = value);
        addText(detailContent, fields, "noiseSettings", "field.noise_settings", "minecraft:overworld");

        String[] biomeMode = {"FIXED"};
        addChoice(detailContent, "field.biome_mode",
                List.of("FIXED", "CHECKERBOARD"), "FIXED", value -> biomeMode[0] = value);
        addText(detailContent, fields, "biomes", "field.biomes", "minecraft:plains");
        addText(detailContent, fields, "spawnEntities", "field.template_entities", "minecraft:zombie");
        addText(detailContent, fields, "spawnCategories", "field.spawn_categories", "");
        addText(detailContent, fields, "structureSets", "field.structure_sets", "");
        addText(detailContent, fields, "maxPerChunk", "field.template_max_per_chunk", "0");
        addText(detailContent, fields, "maxTotal", "field.template_max_total", "0");
        addText(detailContent, fields, "fixedTime", "field.fixed_time", "6000");
        addText(detailContent, fields, "spawnX", "field.spawn_x", "0");
        addText(detailContent, fields, "spawnY", "field.spawn_y", "64");
        addText(detailContent, fields, "spawnZ", "field.spawn_z", "0");
        addText(detailContent, fields, "spawnYaw", "field.spawn_yaw", "0");

        CheckboxComponent lockTime = Components.checkbox(tr("toggle.lock_time"));
        CheckboxComponent lockWeather = Components.checkbox(tr("toggle.lock_weather"));
        CheckboxComponent raining = Components.checkbox(tr("toggle.raining"));
        CheckboxComponent thundering = Components.checkbox(tr("toggle.thundering"));
        CheckboxComponent blockNatural = Components.checkbox(tr("toggle.block_natural"));
        CheckboxComponent blockSpawners = Components.checkbox(tr("toggle.block_spawners"));
        CheckboxComponent blockEggs = Components.checkbox(tr("toggle.block_spawn_eggs"));
        CheckboxComponent blockCommands = Components.checkbox(tr("toggle.block_commands"));
        CheckboxComponent purgeIllegal = Components.checkbox(tr("toggle.purge_illegal"));
        CheckboxComponent customSpawn = Components.checkbox(tr("toggle.custom_spawn"));
        detailContent.child(owo(lockTime));
        detailContent.child(owo(lockWeather));
        detailContent.child(owo(raining));
        detailContent.child(owo(thundering));
        detailContent.child(owo(blockNatural));
        detailContent.child(owo(blockSpawners));
        detailContent.child(owo(blockEggs));
        detailContent.child(owo(blockCommands));
        detailContent.child(owo(purgeIllegal));
        detailContent.child(owo(customSpawn));

        detailContent.child(button(tr("button.save_template"), () -> {
            JsonObject data = new JsonObject();
            data.addProperty("id", value(fields, "id"));
            data.addProperty("displayName", value(fields, "displayName"));
            data.addProperty("description", value(fields, "description"));
            data.addProperty("dimensionType", defaultValue(value(fields, "dimensionType"), "minecraft:overworld"));
            data.addProperty("seed", longValue(fields, "seed", 0L));
            data.addProperty("generator", generator[0]);
            data.addProperty("noiseSettings",
                    defaultValue(value(fields, "noiseSettings"), "minecraft:overworld"));
            data.addProperty("biomeMode", biomeMode[0]);
            data.add("biomes", listJson(value(fields, "biomes")));
            data.addProperty("structureMode", value(fields, "structureSets").isBlank() ? "ALL" : "ALLOW");
            data.add("structures", GSON.toJsonTree(List.of()));
            data.add("structureSets", listJson(value(fields, "structureSets")));
            List<String> entities = list(value(fields, "spawnEntities"));
            List<String> categories = list(value(fields, "spawnCategories"));
            data.addProperty("spawnMode",
                    entities.isEmpty() && categories.isEmpty() ? "ALL" : "ALLOW");
            data.add("spawnEntities", GSON.toJsonTree(entities));
            data.add("spawnCategories", GSON.toJsonTree(categories));
            data.addProperty("maxPerChunk", intValue(fields, "maxPerChunk", 0));
            data.addProperty("maxTotal", intValue(fields, "maxTotal", 0));
            data.addProperty("blockNatural", blockNatural.selected());
            data.addProperty("blockSpawners", blockSpawners.selected());
            data.addProperty("blockSpawnEggs", blockEggs.selected());
            data.addProperty("blockCommands", blockCommands.selected());
            data.addProperty("purgeIllegalOnLoad", purgeIllegal.selected());
            data.addProperty("lockTime", lockTime.selected());
            data.addProperty("fixedTime", intValue(fields, "fixedTime", 6000));
            data.addProperty("lockWeather", lockWeather.selected());
            data.addProperty("raining", raining.selected());
            data.addProperty("thundering", thundering.selected());
            data.addProperty("customSpawn", customSpawn.selected());
            data.addProperty("spawnX", intValue(fields, "spawnX", 0));
            data.addProperty("spawnY", intValue(fields, "spawnY", 64));
            data.addProperty("spawnZ", intValue(fields, "spawnZ", 0));
            data.addProperty("spawnYaw", (float) intValue(fields, "spawnYaw", 0));
            sendAction(GuiAction.TEMPLATE_CREATE, "", data);
        }).sizing(Sizing.fill(100), Sizing.fixed(23)));
        detailContent.child(button(tr("button.cancel"), this::renderEmptyDetail)
                .sizing(Sizing.fill(100), Sizing.fixed(22)));
        scrollDetailToTop();
    }

    // ------------------------------------------------------------------
    // Searchable option picker and the upgraded template/rule editors
    // ------------------------------------------------------------------

    private void showTemplateEditor() {
        templateForm = new TemplateForm();
        rebuildDetailAtTop(this::renderTemplateEditor);
    }

    private void renderTemplateEditor() {
        TemplateForm form = templateForm;
        if (form == null) {
            renderEmptyDetail();
            return;
        }
        detailContent.clearChildren();
        detailContent.child(Components.label(tr("editor.template.title")).color(Color.ofArgb(TEXT)));
        detailContent.child(Components.label(tr("editor.template.hint"))
                .color(Color.ofArgb(MUTED)).maxWidth(290));
        detailContent.child(button(tr("button.hell_preset"), () -> {
            applyHellPreset(form);
            rebuildDetailPreservingScroll(this::renderTemplateEditor);
        }).sizing(Sizing.fill(100), Sizing.fixed(22)));

        boundText(detailContent, "field.template_id", form.id, value -> form.id = value);
        boundText(detailContent, "field.display_name", form.displayName, value -> form.displayName = value);
        boundText(detailContent, "field.description", form.description, value -> form.description = value);
        boundText(detailContent, "field.seed", form.seed, value -> form.seed = value);

        addRegistryPicker(detailContent, "field.dimension_type", OptionKind.DIMENSION_TYPE, false,
                form.dimensionType, List.of(form.dimensionType),
                values -> form.dimensionType = first(values, "minecraft:overworld"));

        addDropdownChoice(detailContent, "field.generator",
                List.of("NOISE", "FLAT", "VOID", "LAYERED"), form.generator, false,
                value -> form.generator = value);

        if ("NOISE".equals(form.generator)) {
            addRegistryPicker(detailContent, "field.noise_settings", OptionKind.NOISE_SETTINGS, false,
                    form.noiseSettings, List.of(form.noiseSettings),
                    values -> form.noiseSettings = first(values, "minecraft:overworld"));
        }

        addDropdownChoice(detailContent, "field.biome_mode",
                List.of("FIXED", "CHECKERBOARD"), form.biomeMode, false,
                value -> form.biomeMode = value);
        addRegistryPicker(detailContent, "field.biomes", OptionKind.BIOME, true,
                joined(form.biomes), form.biomes,
                values -> form.biomes = limitedBiomes(form.biomeMode, values));

        addModeDropdown(detailContent, "field.structure_mode", form.structureMode,
                value -> form.structureMode = value);
        addRegistryPicker(detailContent, "field.structures", OptionKind.STRUCTURE, true,
                joined(form.structures), form.structures,
                values -> form.structures = new ArrayList<>(values));
        addRegistryPicker(detailContent, "field.structure_sets", OptionKind.STRUCTURE_SET, true,
                joined(form.structureSets), form.structureSets,
                values -> form.structureSets = new ArrayList<>(values));
        boundCheckbox(detailContent, "toggle.force_structures", form.forceStructures,
                value -> form.forceStructures = value);
        detailContent.child(Components.label(tr("editor.force_structures_hint"))
                .color(Color.ofArgb(MUTED)).maxWidth(300));
        if (form.forceStructures
                && (!"ALLOW".equals(form.structureMode) || form.structures.isEmpty())) {
            detailContent.child(Components.label(tr("editor.force_requires_whitelist"))
                    .color(Color.ofArgb(0xFFFFB86C)).maxWidth(300));
        }
        if ("VOID".equals(form.generator) || "LAYERED".equals(form.generator)) {
            detailContent.child(Components.label(tr(form.forceStructures
                            ? "editor.structure_forced_note" : "editor.structure_ignored"))
                    .color(Color.ofArgb(0xFFFFB86C)).maxWidth(300));
        }

        addModeDropdown(detailContent, "field.spawn_mode", form.spawnMode,
                value -> form.spawnMode = value);
        addRegistryPicker(detailContent, "field.template_entities", OptionKind.ENTITY_TYPE, true,
                joined(form.spawnEntities), form.spawnEntities,
                values -> form.spawnEntities = new ArrayList<>(values));
        addRegistryPicker(detailContent, "field.spawn_categories", OptionKind.MOB_CATEGORY, true,
                joined(form.spawnCategories), form.spawnCategories,
                values -> form.spawnCategories = new ArrayList<>(values));
        boundCheckbox(detailContent, "toggle.force_spawn", form.forceSpawn,
                value -> form.forceSpawn = value);
        detailContent.child(Components.label(tr("editor.force_spawn_hint"))
                .color(Color.ofArgb(MUTED)).maxWidth(300));
        if (form.forceSpawn
                && (!"ALLOW".equals(form.spawnMode) || form.spawnEntities.isEmpty())) {
            detailContent.child(Components.label(tr("editor.force_requires_whitelist"))
                    .color(Color.ofArgb(0xFFFFB86C)).maxWidth(300));
        }

        boundText(detailContent, "field.template_max_per_chunk", form.maxPerChunk, value -> form.maxPerChunk = value);
        boundText(detailContent, "field.template_max_total", form.maxTotal, value -> form.maxTotal = value);
        boundCheckbox(detailContent, "toggle.block_natural", form.blockNatural, value -> form.blockNatural = value);
        boundCheckbox(detailContent, "toggle.block_spawners", form.blockSpawners, value -> form.blockSpawners = value);
        boundCheckbox(detailContent, "toggle.block_spawn_eggs", form.blockSpawnEggs, value -> form.blockSpawnEggs = value);
        boundCheckbox(detailContent, "toggle.block_commands", form.blockCommands, value -> form.blockCommands = value);
        boundCheckbox(detailContent, "toggle.purge_illegal", form.purgeIllegal, value -> form.purgeIllegal = value);

        boundCheckbox(detailContent, "toggle.lock_time", form.lockTime, value -> form.lockTime = value);
        boundText(detailContent, "field.fixed_time", form.fixedTime, value -> form.fixedTime = value);
        boundCheckbox(detailContent, "toggle.lock_weather", form.lockWeather, value -> form.lockWeather = value);
        boundCheckbox(detailContent, "toggle.raining", form.raining, value -> form.raining = value);
        boundCheckbox(detailContent, "toggle.thundering", form.thundering, value -> form.thundering = value);

        boundCheckbox(detailContent, "toggle.custom_spawn", form.customSpawn, value -> form.customSpawn = value);
        boundText(detailContent, "field.spawn_x", form.spawnX, value -> form.spawnX = value);
        boundText(detailContent, "field.spawn_y", form.spawnY, value -> form.spawnY = value);
        boundText(detailContent, "field.spawn_z", form.spawnZ, value -> form.spawnZ = value);
        boundText(detailContent, "field.spawn_yaw", form.spawnYaw, value -> form.spawnYaw = value);

        if ("LAYERED".equals(form.generator)) {
            renderLayeredSection(form);
        }

        detailContent.child(button(tr("button.save_template"), () -> saveTemplate(form))
                .sizing(Sizing.fill(100), Sizing.fixed(23)));
        detailContent.child(button(tr("button.cancel"), () -> {
            templateForm = null;
            renderEmptyDetail();
        }).sizing(Sizing.fill(100), Sizing.fixed(22)));
    }

    private void renderLayeredSection(TemplateForm form) {
        LayeredForm layered = form.layered;
        detailContent.child(Components.label(tr("editor.layered.title")).color(Color.ofArgb(ACCENT)));
        detailContent.child(Components.label(tr("editor.layered.hint"))
                .color(Color.ofArgb(MUTED)).maxWidth(290));

        detailContent.child(Components.label(tr("editor.layered.fills"))
                .color(Color.ofArgb(MUTED)));
        detailContent.child(Components.label(tr("editor.layered.fills_hint"))
                .color(Color.ofArgb(0xFF6E7681)).maxWidth(300));
        if (layered.fills.isEmpty()) {
            detailContent.child(Components.label(tr("editor.layered.fills_empty"))
                    .color(Color.ofArgb(0xFF6E7681)).maxWidth(300));
        }
        for (int index = 0; index < layered.fills.size(); index++) {
            FillForm fill = layered.fills.get(index);
            int fillIndex = index;
            FlowLayout head = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
            head.gap(4);
            head.child(Components.label(Component.literal("#" + (index + 1)))
                    .color(Color.ofArgb(0xFF6E7681)));
            ButtonComponent blockButton = buttonComponent(Component.literal(fill.block), () ->
                    openOptionPicker(OptionKind.BLOCK, "editor.layered.fill_block", false,
                            List.of(fill.block), values -> {
                                fill.block = first(values, fill.block);
                                rebuildDetailPreservingScroll(this::renderTemplateEditor);
                            }, this::renderTemplateEditor));
            head.child(owo(blockButton).sizing(Sizing.expand(68), Sizing.fixed(19)));
            if (fillIndex > 0) {
                head.child(button(Component.literal("↑"), () -> {
                    java.util.Collections.swap(layered.fills, fillIndex, fillIndex - 1);
                    rebuildDetailPreservingScroll(this::renderTemplateEditor);
                }).sizing(Sizing.fixed(18), Sizing.fixed(19)));
            }
            if (fillIndex < layered.fills.size() - 1) {
                head.child(button(Component.literal("↓"), () -> {
                    java.util.Collections.swap(layered.fills, fillIndex, fillIndex + 1);
                    rebuildDetailPreservingScroll(this::renderTemplateEditor);
                }).sizing(Sizing.fixed(18), Sizing.fixed(19)));
            }
            head.child(button(Component.literal("×"), () -> {
                        layered.fills.remove(fillIndex);
                        rebuildDetailPreservingScroll(this::renderTemplateEditor);
                    }).sizing(Sizing.fixed(22), Sizing.fixed(19)));
            detailContent.child(head);

            FlowLayout numbers = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(20));
            numbers.gap(3);
            boundSmallText(numbers, tr("editor.layered.fill_from_y").getString(),
                    fill.fromY, value -> fill.fromY = value);
            boundSmallText(numbers, tr("editor.layered.fill_to_y").getString(),
                    fill.toY, value -> fill.toY = value);
            detailContent.child(numbers);
        }
        FlowLayout fillActions = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(19));
        fillActions.gap(4);
        fillActions.child(button(tr("button.add_fill"), () -> {
            if (layered.fills.size() < MAX_FILL_LAYERS) {
                layered.fills.add(new FillForm());
                rebuildDetailPreservingScroll(this::renderTemplateEditor);
            }
        }).sizing(Sizing.expand(70), Sizing.fixed(19)));
        if (!layered.fills.isEmpty()) {
            fillActions.child(button(tr("button.clear_fills"), () -> {
                layered.fills.clear();
                rebuildDetailPreservingScroll(this::renderTemplateEditor);
            }).sizing(Sizing.expand(30), Sizing.fixed(19)));
        }
        detailContent.child(fillActions);
        detailContent.child(Components.label(tr("editor.layered.legacy_note"))
                .color(Color.ofArgb(0xFF6E7681)).maxWidth(300));

        addRegistryPicker(detailContent, "field.layer_floor_block", OptionKind.BLOCK, false,
                layered.floorBlock, List.of(layered.floorBlock),
                values -> layered.floorBlock = first(values, "minecraft:stone"));
        addRegistryPicker(detailContent, "field.layer_ceiling_block", OptionKind.BLOCK, false,
                layered.ceilingBlock, List.of(layered.ceilingBlock),
                values -> layered.ceilingBlock = first(values, "minecraft:deepslate"));
        addRegistryPicker(detailContent, "field.layer_border_block", OptionKind.BLOCK, false,
                layered.borderBlock, List.of(layered.borderBlock),
                values -> layered.borderBlock = first(values, "minecraft:bedrock"));
        addRegistryPicker(detailContent, "field.layer_fluid", OptionKind.FLUID, false,
                layered.fluid, List.of(layered.fluid),
                values -> layered.fluid = first(values, "minecraft:lava"));
        boundText(detailContent, "field.layer_floor_y", layered.floorY, value -> layered.floorY = value);
        boundText(detailContent, "field.layer_ceiling_y", layered.ceilingY, value -> layered.ceilingY = value);
        boundText(detailContent, "field.layer_liquid_y", layered.liquidY, value -> layered.liquidY = value);

        detailContent.child(Components.label(tr("editor.layered.ores")).color(Color.ofArgb(MUTED)));
        for (int index = 0; index < layered.ores.size(); index++) {
            OreForm ore = layered.ores.get(index);
            int oreIndex = index;
            FlowLayout head = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
            head.gap(4);
            head.child(Components.label(Component.literal("#" + (index + 1)))
                    .color(Color.ofArgb(0xFF6E7681)));
            ButtonComponent blockButton = buttonComponent(Component.literal(ore.block), () ->
                    openOptionPicker(OptionKind.BLOCK, "field.layer_ore_block", false,
                            List.of(ore.block), values -> {
                                ore.block = first(values, ore.block);
                                rebuildDetailPreservingScroll(this::renderTemplateEditor);
                            }, this::renderTemplateEditor));
            head.child(owo(blockButton).sizing(Sizing.expand(80), Sizing.fixed(19)));
            head.child(button(Component.literal("×"), () -> {
                        layered.ores.remove(oreIndex);
                        rebuildDetailPreservingScroll(this::renderTemplateEditor);
                    }).sizing(Sizing.fixed(22), Sizing.fixed(19)));
            detailContent.child(head);

            FlowLayout numbers = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(20));
            numbers.gap(3);
            boundSmallText(numbers, "Veins", ore.veins, value -> ore.veins = value);
            boundSmallText(numbers, "Size", ore.size, value -> ore.size = value);
            boundSmallText(numbers, "MinY", ore.minY, value -> ore.minY = value);
            boundSmallText(numbers, "MaxY", ore.maxY, value -> ore.maxY = value);
            detailContent.child(numbers);
        }
        detailContent.child(button(tr("button.add_ore"), () -> {
            if (layered.ores.size() < LayeredGeneration.MAX_ORES) {
                layered.ores.add(new OreForm());
                rebuildDetailPreservingScroll(this::renderTemplateEditor);
            }
        }).sizing(Sizing.fill(100), Sizing.fixed(19)));
    }

    private void saveTemplate(TemplateForm form) {
        JsonObject data = new JsonObject();
        data.addProperty("id", form.id.trim());
        data.addProperty("displayName", form.displayName);
        data.addProperty("description", form.description);
        data.addProperty("dimensionType", defaultValue(form.dimensionType, "minecraft:overworld"));
        data.addProperty("seed", longValue(form.seed, 0L));
        data.addProperty("generator", form.generator);
        data.addProperty("noiseSettings", defaultValue(form.noiseSettings, "minecraft:overworld"));
        data.addProperty("biomeMode", form.biomeMode);
        data.add("biomes", GSON.toJsonTree(form.biomes));
        data.addProperty("structureMode", TemplateDraft.normalizeMode(form.structureMode));
        data.add("structures", GSON.toJsonTree(form.structures));
        data.add("structureSets", GSON.toJsonTree(form.structureSets));
        data.addProperty("forceStructures", form.forceStructures);
        data.addProperty("spawnMode", TemplateDraft.normalizeMode(form.spawnMode));
        data.add("spawnEntities", GSON.toJsonTree(form.spawnEntities));
        data.add("spawnCategories", GSON.toJsonTree(form.spawnCategories));
        data.addProperty("forceSpawn", form.forceSpawn);
        data.addProperty("maxPerChunk", intValue(form.maxPerChunk, 0));
        data.addProperty("maxTotal", intValue(form.maxTotal, 0));
        data.addProperty("blockNatural", form.blockNatural);
        data.addProperty("blockSpawners", form.blockSpawners);
        data.addProperty("blockSpawnEggs", form.blockSpawnEggs);
        data.addProperty("blockCommands", form.blockCommands);
        data.addProperty("purgeIllegalOnLoad", form.purgeIllegal);
        data.addProperty("lockTime", form.lockTime);
        data.addProperty("fixedTime", intValue(form.fixedTime, 6000));
        data.addProperty("lockWeather", form.lockWeather);
        data.addProperty("raining", form.raining);
        data.addProperty("thundering", form.thundering);
        data.addProperty("customSpawn", form.customSpawn);
        data.addProperty("spawnX", intValue(form.spawnX, 0));
        data.addProperty("spawnY", intValue(form.spawnY, 64));
        data.addProperty("spawnZ", intValue(form.spawnZ, 0));
        data.addProperty("spawnYaw", (float) intValue(form.spawnYaw, 0));
        data.add("layered", GSON.toJsonTree(toLayered(form.layered)));
        sendAction(GuiAction.TEMPLATE_CREATE, "", data);
    }

    private static LayeredGeneration toLayered(LayeredForm form) {
        List<LayeredGeneration.OreLayer> ores = new ArrayList<>();
        for (OreForm ore : form.ores) {
            ores.add(new LayeredGeneration.OreLayer(
                    defaultValue(ore.block, "minecraft:iron_ore"),
                    intValue(ore.veins, 8),
                    intValue(ore.size, 9),
                    intValue(ore.minY, 5),
                    intValue(ore.maxY, 64)
            ));
        }
        List<LayeredGeneration.FillLayer> fills = new ArrayList<>();
        for (FillForm fill : form.fills) {
            fills.add(new LayeredGeneration.FillLayer(
                    defaultValue(fill.block, "minecraft:stone"),
                    intValue(fill.fromY, 0),
                    intValue(fill.toY, 0)
            ));
        }
        return new LayeredGeneration(
                defaultValue(form.floorBlock, "minecraft:stone"),
                defaultValue(form.ceilingBlock, "minecraft:deepslate"),
                defaultValue(form.borderBlock, "minecraft:bedrock"),
                defaultValue(form.fluid, "minecraft:lava"),
                autoInt(form.floorY, LayeredGeneration.AUTO),
                autoInt(form.ceilingY, LayeredGeneration.AUTO),
                autoInt(form.liquidY, LayeredGeneration.NO_LIQUID),
                ores,
                fills
        );
    }

    private static int autoInt(String value, int fallback) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static void applyHellPreset(TemplateForm form) {
        form.generator = "LAYERED";
        form.dimensionType = "adtmanagement:custom_hell";
        form.biomeMode = "FIXED";
        form.biomes = new ArrayList<>(List.of("minecraft:plains"));
        form.noiseSettings = "minecraft:overworld";
        form.structureMode = "ALL";
        form.structures = new ArrayList<>();
        form.structureSets = new ArrayList<>();
        form.spawnMode = "ALL";
        form.spawnEntities = new ArrayList<>();
        form.spawnCategories = new ArrayList<>();
        form.maxPerChunk = "0";
        form.maxTotal = "0";
        form.blockNatural = false;
        form.blockSpawners = false;
        form.blockSpawnEggs = false;
        form.blockCommands = false;
        form.purgeIllegal = false;
        form.layered = new LayeredForm();
        form.layered.floorBlock = "minecraft:stone";
        form.layered.ceilingBlock = "minecraft:deepslate";
        form.layered.borderBlock = "minecraft:bedrock";
        form.layered.fluid = "minecraft:lava";
        // The layered generator only replaces solid floor/ceiling blocks. Keep
        // the default ores inside the solid floor (Y=5..32) and leave the
        // 33..200 cavity open, with a single lava layer directly above the
        // floor. This makes the preset produce visible ores instead of veins
        // floating in air.
        form.layered.floorY = "32";
        form.layered.ceilingY = "200";
        form.layered.liquidY = "33";
        form.layered.ores.add(new OreForm("minecraft:iron_ore", "8", "9", "5", "31"));
        form.layered.ores.add(new OreForm("minecraft:gold_ore", "4", "7", "5", "28"));
        form.layered.ores.add(new OreForm("minecraft:redstone_ore", "6", "8", "5", "24"));
        form.layered.ores.add(new OreForm("minecraft:diamond_ore", "1", "4", "5", "16"));
        form.layered.ores.add(new OreForm("minecraft:ancient_debris", "1", "3", "5", "12"));
        form.layered.fills.add(new FillForm("minecraft:stone", "1", "32"));
        form.layered.fills.add(new FillForm("minecraft:lava", "33", "33"));
        form.layered.fills.add(new FillForm("minecraft:deepslate", "200", "254"));
    }

    private void showRuleEditor(String dimensionId) {
        ruleForm = RuleForm.from(dimensionId, detailFields);
        rebuildDetailAtTop(this::renderRuleEditor);
    }

    private void renderRuleEditor() {
        RuleForm form = ruleForm;
        if (form == null) {
            renderEmptyDetail();
            return;
        }
        detailContent.clearChildren();
        detailContent.child(Components.label(tr("editor.rule.title")).color(Color.ofArgb(TEXT)));
        detailContent.child(Components.label(Component.literal(form.dimensionId))
                .color(Color.ofArgb(ACCENT)).maxWidth(290));
        addModeDropdown(detailContent, "field.mode", form.mode, value -> form.mode = value);
        addRegistryPicker(detailContent, "field.entities", OptionKind.ENTITY_TYPE, true,
                joined(form.entities), form.entities,
                values -> form.entities = new ArrayList<>(values));
        addRegistryPicker(detailContent, "field.categories", OptionKind.MOB_CATEGORY, true,
                joined(form.categories), form.categories,
                values -> form.categories = new ArrayList<>(values));
        boundCheckbox(detailContent, "toggle.force_spawn", form.forceSpawn,
                value -> form.forceSpawn = value);
        detailContent.child(Components.label(tr("editor.force_spawn_hint"))
                .color(Color.ofArgb(MUTED)).maxWidth(300));
        if (form.forceSpawn
                && (!"ALLOW".equals(form.mode) || form.entities.isEmpty())) {
            detailContent.child(Components.label(tr("editor.force_requires_whitelist"))
                    .color(Color.ofArgb(0xFFFFB86C)).maxWidth(300));
        }
        boundText(detailContent, "field.max_per_chunk", form.maxPerChunk, value -> form.maxPerChunk = value);
        boundText(detailContent, "field.max_total", form.maxTotal, value -> form.maxTotal = value);
        boundText(detailContent, "field.fixed_time", form.fixedTime, value -> form.fixedTime = value);
        boundCheckbox(detailContent, "toggle.lock_time", form.lockTime, value -> form.lockTime = value);
        boundCheckbox(detailContent, "toggle.lock_weather", form.lockWeather, value -> form.lockWeather = value);
        boundCheckbox(detailContent, "toggle.raining", form.raining, value -> form.raining = value);
        boundCheckbox(detailContent, "toggle.thundering", form.thundering, value -> form.thundering = value);
        boundCheckbox(detailContent, "toggle.block_natural", form.blockNatural, value -> form.blockNatural = value);
        boundCheckbox(detailContent, "toggle.block_spawners", form.blockSpawners, value -> form.blockSpawners = value);
        boundCheckbox(detailContent, "toggle.block_spawn_eggs", form.blockSpawnEggs, value -> form.blockSpawnEggs = value);
        boundCheckbox(detailContent, "toggle.block_commands", form.blockCommands, value -> form.blockCommands = value);
        boundCheckbox(detailContent, "toggle.purge_illegal", form.purgeIllegal, value -> form.purgeIllegal = value);
        detailContent.child(button(tr("button.save_rule"), () -> {
            JsonObject data = new JsonObject();
            data.addProperty("id", form.dimensionId);
            data.addProperty("mode", TemplateDraft.normalizeMode(form.mode));
            data.add("entities", GSON.toJsonTree(form.entities));
            data.add("categories", GSON.toJsonTree(form.categories));
            data.addProperty("maxPerChunk", intValue(form.maxPerChunk, 0));
            data.addProperty("maxTotal", intValue(form.maxTotal, 0));
            data.addProperty("blockNatural", form.blockNatural);
            data.addProperty("blockSpawners", form.blockSpawners);
            data.addProperty("blockSpawnEggs", form.blockSpawnEggs);
            data.addProperty("blockCommands", form.blockCommands);
            data.addProperty("purgeIllegalOnLoad", form.purgeIllegal);
            data.addProperty("forceSpawn", form.forceSpawn);
            data.addProperty("lockTime", form.lockTime);
            data.addProperty("fixedTime", intValue(form.fixedTime, 6000));
            data.addProperty("lockWeather", form.lockWeather);
            data.addProperty("raining", form.raining);
            data.addProperty("thundering", form.thundering);
            sendAction(GuiAction.RULE_UPDATE, form.dimensionId, data);
        }).sizing(Sizing.fill(100), Sizing.fixed(23)));
        detailContent.child(button(tr("button.cancel"), () -> {
            ruleForm = null;
            renderEmptyDetail();
        }).sizing(Sizing.fill(100), Sizing.fixed(22)));
    }

    private void boundText(FlowLayout parent, String labelKey, String initial, Consumer<String> setter) {
        parent.child(Components.label(tr(labelKey)).color(Color.ofArgb(MUTED)));
        TextBoxComponent box = Components.textBox(Sizing.fill(100));
        box.setMaxLength(512);
        box.text(initial == null ? "" : initial);
        box.onChanged().subscribe(value -> setter.accept(value));
        parent.child(owo(box).sizing(Sizing.fill(100), Sizing.fixed(20)));
    }

    private void boundSmallText(FlowLayout parent, String hint, String initial, Consumer<String> setter) {
        TextBoxComponent box = Components.textBox(Sizing.expand(25));
        box.setHint(Component.literal(hint));
        box.setMaxLength(16);
        box.text(initial == null ? "" : initial);
        box.onChanged().subscribe(value -> setter.accept(value));
        parent.child(owo(box).sizing(Sizing.expand(25), Sizing.fixed(20)));
    }

    private void boundCheckbox(FlowLayout parent, String labelKey, boolean checked, Consumer<Boolean> setter) {
        CheckboxComponent box = Components.checkbox(tr(labelKey));
        box.checked(checked);
        box.onChanged(setter);
        parent.child(owo(box));
    }

    private void addDropdownChoice(
            FlowLayout parent,
            String labelKey,
            List<String> values,
            String selected,
            boolean modeLabels,
            Consumer<String> onChange
    ) {
        parent.child(Components.label(tr(labelKey)).color(Color.ofArgb(MUTED)));
        ButtonComponent[] holder = new ButtonComponent[1];
        holder[0] = buttonComponent(modeLabels ? modeLabel(selected) : Component.literal(selected),
                () -> openDropdown(holder[0], values, modeLabels, value -> {
                    onChange.accept(value);
                    rerenderActiveEditor();
                }));
        parent.child(owo(holder[0]).sizing(Sizing.fill(100), Sizing.fixed(20)));
    }

    private void addModeDropdown(FlowLayout parent, String labelKey, String selected, Consumer<String> onChange) {
        addDropdownChoice(parent, labelKey, List.of("ALLOW", "DENY", "ALL"), selected, true, onChange);
    }

    private void openDropdown(
            ButtonComponent anchor,
            List<String> values,
            boolean modeLabels,
            Consumer<String> onChange
    ) {
        if (uiAdapter == null) {
            return;
        }
        DropdownComponent.openContextMenu(this, uiAdapter.rootComponent,
                (root, dropdown) -> root.child(dropdown),
                anchor.getX() + anchor.getWidth() / 2.0,
                anchor.getY() + anchor.getHeight(),
                dropdown -> {
                    for (String value : values) {
                        dropdown.button(modeLabels ? modeLabel(value) : Component.literal(value),
                                clicked -> {
                                    onChange.accept(value);
                                    clicked.closeWhenNotHovered(true);
                                });
                    }
                });
    }

    private static Component modeLabel(String raw) {
        return Component.translatable(TemplateDraft.modeTranslationKey(raw));
    }

    /** Package-private for the mapping test; the UI never sends localized text. */
    static String modeKey(String raw) {
        return TemplateDraft.modeTranslationKey(raw);
    }

    private void addRegistryPicker(
            FlowLayout parent,
            String labelKey,
            OptionKind kind,
            boolean multi,
            String display,
            List<String> selected,
            Consumer<List<String>> onPick
    ) {
        parent.child(Components.label(tr(labelKey)).color(Color.ofArgb(MUTED)));
        FlowLayout row = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
        row.gap(4);
        row.child(owo(Components.label(Component.literal(shortList(display)))
                        .color(Color.ofArgb(0xFFC9D1D9))
                        .maxWidth(190))
                .sizing(Sizing.expand(72), Sizing.content()));
        row.child(button(tr("button.choose"), () -> openOptionPicker(kind, labelKey, multi,
                        selected, values -> {
                            onPick.accept(values);
                            rerenderActiveEditor();
                        }, this::rerenderActiveEditor))
                .sizing(Sizing.fixed(52), Sizing.fixed(19)));
        parent.child(row);
        if (multi) {
            selectedChips(parent, selected, value -> {
                List<String> next = new ArrayList<>(selected);
                next.remove(value);
                onPick.accept(next);
                rerenderActiveEditor();
            });
        }
    }

    private void selectedChips(FlowLayout parent, List<String> values, Consumer<String> remove) {
        if (values == null || values.isEmpty()) {
            parent.child(Components.label(tr("picker.none_selected"))
                    .color(Color.ofArgb(0xFF6E7681)));
            return;
        }
        for (String value : values) {
            FlowLayout row = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(18));
            row.gap(4);
            row.child(owo(Components.label(Component.literal(value))
                            .color(Color.ofArgb(TEXT)).maxWidth(230))
                    .sizing(Sizing.expand(90), Sizing.content()));
            row.child(button(Component.literal("×"), () -> remove.accept(value))
                    .sizing(Sizing.fixed(20), Sizing.fixed(18)));
            parent.child(row);
        }
    }

    private void rerenderActiveEditor() {
        if (templateForm != null) {
            rebuildDetailPreservingScroll(this::renderTemplateEditor);
        } else if (ruleForm != null) {
            rebuildDetailPreservingScroll(this::renderRuleEditor);
        } else {
            renderEmptyDetail();
        }
    }

    private void openOptionPicker(
            OptionKind kind,
            String titleKey,
            boolean multi,
            List<String> initial,
            Consumer<List<String>> onDone,
            Runnable onCancel
    ) {
        Picker next = new Picker();
        next.kind = kind;
        next.titleKey = titleKey;
        next.multi = multi;
        next.selected = new ArrayList<>(initial == null ? List.of() : initial);
        next.onDone = onDone;
        next.onCancel = onCancel;
        next.returnOffset = captureDetailOffset();
        next.serial = ++pickerSerial;
        picker = next;
        renderPicker();
        requestPickerPage(0);
    }

    private void openLocalPicker(
            String titleKey,
            List<GuiOption> source,
            String selected,
            Consumer<String> onDone,
            Runnable onCancel
    ) {
        Picker next = new Picker();
        next.titleKey = titleKey;
        next.source = source;
        next.multi = false;
        next.selected = selected == null || selected.isBlank()
                ? new ArrayList<>() : new ArrayList<>(List.of(selected));
        next.onDone = values -> {
            if (!values.isEmpty()) {
                onDone.accept(values.getFirst());
            }
        };
        next.onCancel = onCancel;
        next.returnOffset = captureDetailOffset();
        next.serial = ++pickerSerial;
        picker = next;
        renderPicker();
        renderPickerResults();
    }

    private void renderPicker() {
        Picker current = picker;
        if (current == null) {
            return;
        }
        detailContent.clearChildren();
        detailContent.child(Components.label(tr(current.titleKey)).color(Color.ofArgb(TEXT)));
        detailContent.child(Components.label(tr("picker.hint")).color(Color.ofArgb(MUTED)).maxWidth(290));
        pickerSearch = Components.textBox(Sizing.fill(100));
        pickerSearch.setHint(tr("picker.search_hint"));
        pickerSearch.setMaxLength(96);
        pickerSearch.text(current.query);
        pickerSearch.onChanged().subscribe(value -> {
            Picker active = picker;
            if (active == null) {
                return;
            }
            active.query = value == null ? "" : value;
            active.changedAt = System.currentTimeMillis();
            if (active.kind == null) {
                active.page = 0;
                renderPickerResults();
            }
        });
        detailContent.child(owo(pickerSearch).sizing(Sizing.fill(100), Sizing.fixed(20)));
        FlowLayout actions = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(20));
        actions.gap(4);
        actions.child(button(tr("button.search"), () -> {
                    if (pickerSearch != null && current.query != null) {
                        String text = pickerSearch.getValue();
                        current.query = text == null ? "" : text;
                    }
                    requestPickerPage(0);
                })
                .sizing(Sizing.expand(34), Sizing.fixed(20)));
        if (current.multi) {
            actions.child(button(tr("button.clear"), () -> {
                        current.selected.clear();
                        renderPickerResults();
                    })
                    .sizing(Sizing.expand(32), Sizing.fixed(20)));
        }
        actions.child(button(tr("button.cancel"), this::cancelPicker)
                .sizing(Sizing.expand(32), Sizing.fixed(20)));
        detailContent.child(actions);
        pickerStatus = Components.label(tr("picker.loading")).color(Color.ofArgb(MUTED));
        detailContent.child(pickerStatus);
        pickerResults = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        pickerResults.gap(2);
        detailContent.child(pickerResults);
        FlowLayout paging = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(20));
        paging.gap(4);
        paging.child(button(Component.literal("◀"), () -> requestPickerPage(current.page - 1))
                .sizing(Sizing.fixed(30), Sizing.fixed(20)));
        pickerPageLabel = Components.label(Component.literal("1")).color(Color.ofArgb(MUTED));
        paging.child(owo(pickerPageLabel).sizing(Sizing.expand(100), Sizing.content()));
        paging.child(button(Component.literal("▶"), () -> requestPickerPage(current.page + 1))
                .sizing(Sizing.fixed(30), Sizing.fixed(20)));
        detailContent.child(paging);
        if (current.multi) {
            detailContent.child(button(tr("button.done"), () -> {
                if (picker != null) {
                    finishPicker(new ArrayList<>(picker.selected));
                }
            }).sizing(Sizing.fill(100), Sizing.fixed(22)));
        }
        renderPickerResults();
        scrollDetailToTop();
    }

    private void requestPickerPage(int page) {
        Picker current = picker;
        if (current == null) {
            return;
        }
        int pages = Math.max(1,
                (current.total + OptionResponsePayload.MAX_OPTIONS - 1) / OptionResponsePayload.MAX_OPTIONS);
        current.page = Math.min(Math.max(0, page), pages - 1);
        current.lastRequestedQuery = current.query;
        if (current.kind == null) {
            renderPickerResults();
            return;
        }
        int token = ++current.requestSerial;
        current.loading = true;
        if (pickerStatus != null) {
            pickerStatus.text(tr("picker.loading"));
        }
        OptionRequestController.request(current.kind, current.query, current.page, response -> {
            if (picker != current || current.requestSerial != token) {
                return;
            }
            current.loading = false;
            current.options = response.options();
            current.total = response.total();
            current.page = response.page();
            current.error = response.error();
            renderPickerResults();
        });
    }

    private void renderPickerResults() {
        Picker current = picker;
        if (current == null || pickerResults == null) {
            return;
        }
        List<GuiOption> pageOptions;
        int total;
        if (current.kind == null) {
            String needle = current.query == null ? "" : current.query.trim().toLowerCase(Locale.ROOT);
            List<GuiOption> filtered = current.source == null ? List.of() : current.source.stream()
                    .filter(option -> needle.isEmpty()
                            || option.value().toLowerCase(Locale.ROOT).contains(needle)
                            || option.label().toLowerCase(Locale.ROOT).contains(needle))
                    .toList();
            total = filtered.size();
            int pages = Math.max(1,
                    (total + OptionResponsePayload.MAX_OPTIONS - 1) / OptionResponsePayload.MAX_OPTIONS);
            current.page = Math.min(current.page, pages - 1);
            int from = Math.min(filtered.size(), current.page * OptionResponsePayload.MAX_OPTIONS);
            int to = Math.min(filtered.size(), from + OptionResponsePayload.MAX_OPTIONS);
            pageOptions = filtered.subList(from, to);
        } else {
            pageOptions = current.options;
            total = current.total;
        }
        current.total = total;
        int pages = Math.max(1, (total + OptionResponsePayload.MAX_OPTIONS - 1) / OptionResponsePayload.MAX_OPTIONS);
        current.page = Math.min(Math.max(0, current.page), pages - 1);
        pickerResults.clearChildren();
        if (current.error != null && !current.error.isBlank()) {
            pickerStatus.text(Component.literal(current.error));
            pickerStatus.color(Color.ofArgb(DANGER));
        } else {
            pickerStatus.text(tr("picker.result_count", total, current.page + 1, pages));
            pickerStatus.color(Color.ofArgb(MUTED));
        }
        pickerPageLabel.text(Component.literal((current.page + 1) + " / " + pages));
        if (pageOptions.isEmpty()) {
            pickerResults.child(Components.label(tr("picker.empty")).color(Color.ofArgb(MUTED)));
            return;
        }
        for (GuiOption option : pageOptions) {
            boolean selected = current.selected.contains(option.value());
            String text = option.label().equals(option.value())
                    ? option.value() : option.value() + "  ·  " + option.label();
            ButtonComponent entry = buttonComponent(Component.literal(text), () -> {
                if (current.multi) {
                    if (current.selected.contains(option.value())) {
                        current.selected.remove(option.value());
                    } else {
                        current.selected.add(option.value());
                    }
                    renderPickerResults();
                } else {
                    finishPicker(List.of(option.value()));
                }
            });
            styleChoice(entry, selected);
            pickerResults.child(owo(entry).sizing(Sizing.fill(100), Sizing.fixed(18)));
        }
    }

    private void cancelPicker() {
        Picker current = picker;
        double returnOffset = current == null ? captureDetailOffset() : current.returnOffset;
        picker = null;
        pickerResults = null;
        pickerSearch = null;
        if (current != null && current.onCancel != null) {
            current.onCancel.run();
        } else {
            renderEmptyDetail();
        }
        restoreDetailOffset(returnOffset);
    }

    private void finishPicker(List<String> values) {
        Picker current = picker;
        double returnOffset = current == null ? captureDetailOffset() : current.returnOffset;
        picker = null;
        pickerResults = null;
        pickerSearch = null;
        if (current != null && current.onDone != null) {
            current.onDone.accept(values);
        } else {
            renderEmptyDetail();
        }
        restoreDetailOffset(returnOffset);
    }

    private static String joined(List<String> values) {
        return values == null || values.isEmpty() ? "" : String.join(", ", values);
    }

    private static String shortList(String value) {
        if (value == null || value.isBlank()) {
            return "—";
        }
        return value.length() <= 52 ? value : value.substring(0, 51) + "…";
    }

    private static String first(List<String> values, String fallback) {
        return values == null || values.isEmpty() ? fallback : values.getFirst();
    }

    private static List<String> limitedBiomes(String mode, List<String> values) {
        if (values == null || values.isEmpty()) {
            return new ArrayList<>();
        }
        if ("FIXED".equalsIgnoreCase(mode)) {
            return new ArrayList<>(List.of(values.getFirst()));
        }
        return new ArrayList<>(values);
    }

    private static int intValue(String value, int fallback) {
        try {
            return Integer.parseInt(value == null ? "" : value.trim());
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static long longValue(String value, long fallback) {
        try {
            return Long.parseLong(value == null ? "" : value.trim());
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static final class TemplateForm {
        String id = "adt:my_dimension";
        String displayName = Component.translatable("gui.adtmanagement.default.display_name").getString();
        String description = "";
        String dimensionType = "minecraft:overworld";
        String seed = "0";
        String generator = "NOISE";
        String noiseSettings = "minecraft:overworld";
        String biomeMode = "FIXED";
        List<String> biomes = new ArrayList<>(List.of("minecraft:plains"));
        String structureMode = "ALL";
        List<String> structures = new ArrayList<>();
        List<String> structureSets = new ArrayList<>();
        boolean forceStructures;
        String spawnMode = "ALL";
        List<String> spawnEntities = new ArrayList<>();
        List<String> spawnCategories = new ArrayList<>();
        boolean forceSpawn;
        String maxPerChunk = "0";
        String maxTotal = "0";
        boolean blockNatural;
        boolean blockSpawnEggs;
        boolean blockSpawners;
        boolean blockCommands;
        boolean purgeIllegal;
        boolean lockTime;
        String fixedTime = "6000";
        boolean lockWeather;
        boolean raining;
        boolean thundering;
        boolean customSpawn;
        String spawnX = "0";
        String spawnY = "64";
        String spawnZ = "0";
        String spawnYaw = "0";
        LayeredForm layered = new LayeredForm();
    }

    private static final class LayeredForm {
        String floorBlock = "minecraft:stone";
        String ceilingBlock = "minecraft:deepslate";
        String borderBlock = "minecraft:bedrock";
        String fluid = "minecraft:lava";
        String floorY = "";
        String ceilingY = "";
        String liquidY = "";
        List<OreForm> ores = new ArrayList<>();
        List<FillForm> fills = new ArrayList<>();
    }

    private static final class FillForm {
        String block;
        String fromY;
        String toY;

        FillForm() {
            this("minecraft:stone", "1", "32");
        }

        FillForm(String block, String fromY, String toY) {
            this.block = block;
            this.fromY = fromY;
            this.toY = toY;
        }
    }

    private static final class OreForm {
        String block;
        String veins;
        String size;
        String minY;
        String maxY;

        OreForm() {
            this("minecraft:iron_ore", "8", "9", "5", "64");
        }

        OreForm(String block, String veins, String size, String minY, String maxY) {
            this.block = block;
            this.veins = veins;
            this.size = size;
            this.minY = minY;
            this.maxY = maxY;
        }
    }

    private static final class RuleForm {
        String dimensionId = "";
        String mode = "ALLOW";
        List<String> entities = new ArrayList<>();
        List<String> categories = new ArrayList<>();
        String maxPerChunk = "0";
        String maxTotal = "0";
        boolean lockTime;
        String fixedTime = "6000";
        boolean lockWeather;
        boolean raining;
        boolean thundering;
        boolean blockNatural;
        boolean blockSpawners;
        boolean blockSpawnEggs;
        boolean blockCommands;
        boolean purgeIllegal;
        boolean forceSpawn;

        static RuleForm from(String dimensionId, List<GuiField> fields) {
            RuleForm form = new RuleForm();
            form.dimensionId = dimensionId;
            form.mode = TemplateDraft.normalizeMode(field(fields, "mode"));
            form.entities = new ArrayList<>(list(field(fields, "entities")));
            form.categories = new ArrayList<>(list(field(fields, "categories")));
            form.maxPerChunk = defaultValue(field(fields, "maxPerChunk"), "0");
            form.maxTotal = defaultValue(field(fields, "maxTotal"), "0");
            form.fixedTime = defaultValue(field(fields, "fixedTime"), "6000");
            form.lockTime = Boolean.parseBoolean(field(fields, "lockTime"));
            form.lockWeather = Boolean.parseBoolean(field(fields, "lockWeather"));
            form.raining = Boolean.parseBoolean(field(fields, "raining"));
            form.thundering = Boolean.parseBoolean(field(fields, "thundering"));
            form.blockNatural = Boolean.parseBoolean(field(fields, "blockNatural"));
            form.blockSpawners = Boolean.parseBoolean(field(fields, "blockSpawners"));
            form.blockSpawnEggs = Boolean.parseBoolean(field(fields, "blockSpawnEggs"));
            form.blockCommands = Boolean.parseBoolean(field(fields, "blockCommands"));
            form.purgeIllegal = Boolean.parseBoolean(field(fields, "purgeIllegalOnLoad"));
            form.forceSpawn = Boolean.parseBoolean(field(fields, "forceSpawn"));
            return form;
        }

        private static String field(List<GuiField> fields, String key) {
            if (fields == null) {
                return "";
            }
            for (GuiField field : fields) {
                if (field.key().equalsIgnoreCase(key)) {
                    return field.value();
                }
            }
            return "";
        }
    }

    private final class Picker {
        OptionKind kind;
        List<GuiOption> source;
        String titleKey = "picker.title";
        boolean multi;
        List<String> selected = new ArrayList<>();
        Consumer<List<String>> onDone;
        Runnable onCancel;
        String query = "";
        int page;
        int total;
        int requestSerial;
        int serial;
        long changedAt;
        String lastRequestedQuery = "";
        List<GuiOption> options = List.of();
        String error = "";
        boolean loading;
        double returnOffset;
    }

    /**
     * Exclusive choice chips: the selected value is highlighted by the renderer and
     * reported through {@code onChange}. All chips stay interactive, which is what
     * {@code ButtonComponent#active} must never be used for (it drops input).
     */
    private void addChoice(
            FlowLayout parent,
            String labelKey,
            List<String> values,
            String initial,
            java.util.function.Consumer<String> onChange
    ) {
        parent.child(Components.label(tr(labelKey)).color(Color.ofArgb(MUTED)));
        FlowLayout row = Containers.horizontalFlow(Sizing.fill(100), Sizing.content());
        row.gap(4);
        Map<String, ButtonComponent> buttons = new LinkedHashMap<>();
        // `expand(100)` on several siblings makes each of them claim the full
        // remaining width, which pushed every chip after the first one outside
        // the visible pane. Split the row instead so all choices stay clickable.
        int chipPercent = Math.max(20, 100 / Math.max(1, values.size()) - 1);
        for (String value : values) {
            ButtonComponent chip = Components.button(Component.literal(value), clicked -> {
                onChange.accept(value);
                buttons.forEach((key, button) -> styleChoice(button, key.equals(value)));
            }).textShadow(false);
            styleChoice(chip, value.equals(initial));
            buttons.put(value, chip);
            row.child(owo(chip).sizing(Sizing.expand(chipPercent), Sizing.fixed(20)));
        }
        parent.child(row);
    }

    private static void styleChoice(ButtonComponent chip, boolean selected) {
        chip.renderer(ButtonComponent.Renderer.flat(
                selected ? 0x3359A7FF : 0xFF2D333B,
                selected ? 0x4459A7FF : 0xFF3D4752,
                0xFF1B2027
        ));
    }

    /**
     * Registry facet bars: one paged row of scan categories and one of mod
     * namespaces. Values use the {@code cat:}/{@code mod:} syntax understood by the
     * server-side registry index, and both facets combine with AND.
     */
    private void rebuildRegistryFilters() {
        if (registryFilterBar == null) {
            return;
        }
        registryFilterBar.clearChildren();
        if (view != GuiView.REGISTRY) {
            return;
        }
        List<GuiOption> categories = registryOptions.stream()
                .filter(option -> option.value().startsWith("cat:"))
                .toList();
        List<GuiOption> mods = registryOptions.stream()
                .filter(option -> option.value().startsWith("mod:"))
                .toList();
        FlowLayout pinnedRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(20));
        pinnedRow.gap(3);
        pinnedRow.child(owo(Components.label(tr("filter.category"))
                        .color(Color.ofArgb(MUTED)).maxWidth(narrow ? 36 : 50))
                .sizing(Sizing.fixed(narrow ? 38 : 52), Sizing.fixed(20)));
        pinnedRow.child(owo(facetChip(tr("filter.all"),
                        filterCategory.isBlank() && filterNamespace.isBlank(),
                        () -> {
                            filterCategory = "";
                            filterNamespace = "";
                            updateRegistryFilter();
                        }))
                .sizing(Sizing.fixed(narrow ? 28 : 36), Sizing.fixed(20)));
        List<String> pinnedValues = List.of(
                "cat:entity_types", "cat:structures", "cat:biomes", "group:terrain");
        for (String value : pinnedValues) {
            GuiOption option = registryOptions.stream()
                    .filter(candidate -> candidate.value().equals(value))
                    .findFirst().orElse(new GuiOption(value, value, 0));
            pinnedRow.child(owo(facetChip(facetLabelFor(option), value.equals(filterCategory),
                            () -> {
                                filterCategory = value.equals(filterCategory) ? "" : value;
                                updateRegistryFilter();
                            }))
                    .sizing(Sizing.expand(18), Sizing.fixed(20)));
        }
        registryFilterBar.child(pinnedRow);

        FlowLayout moreRow = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(20));
        moreRow.gap(4);
        moreRow.child(button(tr("filter.more_categories"),
                        () -> openLocalPicker("filter.more_categories", categories, filterCategory,
                                value -> {
                                    filterCategory = value;
                                    renderEmptyDetail();
                                    updateRegistryFilter();
                                }, this::renderEmptyDetail))
                .sizing(Sizing.expand(42), Sizing.fixed(20)));
        moreRow.child(button(tr("filter.mods"),
                        () -> openLocalPicker("filter.mods", mods,
                                filterNamespace.isBlank() ? "" : "mod:" + filterNamespace,
                                value -> {
                                    filterNamespace = value.startsWith("mod:")
                                            ? value.substring(4) : "";
                                    renderEmptyDetail();
                                    updateRegistryFilter();
                                }, this::renderEmptyDetail))
                .sizing(Sizing.expand(42), Sizing.fixed(20)));
        if (!filterCategory.isBlank()
                && !List.of("cat:entity_types", "cat:structures", "cat:biomes", "group:terrain")
                .contains(filterCategory)) {
            moreRow.child(owo(Components.label(Component.literal(shortList(filterCategory)))
                            .color(Color.ofArgb(ACCENT)).maxWidth(90))
                    .sizing(Sizing.expand(16), Sizing.content()));
        }
        if (!filterCategory.isBlank() || !filterNamespace.isBlank()) {
            moreRow.child(button(Component.literal("×"), () -> {
                        filterCategory = "";
                        filterNamespace = "";
                        updateRegistryFilter();
                    })
                    .sizing(Sizing.fixed(22), Sizing.fixed(20)));
        }
        registryFilterBar.child(moreRow);
    }

    private void addFacetRow(
            FlowLayout parent,
            String labelKey,
            List<GuiOption> options,
            String selected,
            int chipPage,
            int perPage,
            java.util.function.IntConsumer pageSetter,
            java.util.function.Consumer<String> selector
    ) {
        FlowLayout row = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(20));
        row.gap(4);
        // Content sizing plus maxWidth wraps at 52 instead of 0: OWO's
        // LabelComponent wraps before applying a fixed width, which turned
        // "分类" into one glyph per line.
        row.child(owo(Components.label(tr(labelKey))
                .color(Color.ofArgb(MUTED))
                .maxWidth(narrow ? 40 : 52)));

        int pages = Math.max(1, (options.size() + perPage - 1) / perPage);
        int current = Math.min(Math.max(0, chipPage), pages - 1);

        row.child(owo(facetChip(tr("filter.all"), selected.isEmpty(), () -> selector.accept("")))
                .sizing(Sizing.fixed(narrow ? 32 : 40), Sizing.fixed(20)));

        int from = current * perPage;
        int to = Math.min(options.size(), from + perPage);
        // Same expand(100) trap as the choice chips: every facet chip would
        // request the whole row and only the first one would be visible.
        int chipPercent = Math.max(12, 100 / Math.max(1, to - from) - 2);
        for (GuiOption option : options.subList(from, to)) {
            String value = option.value().substring(option.value().indexOf(':') + 1);
            row.child(owo(facetChip(Component.literal(facetLabel(option.label())), value.equals(selected),
                            () -> selector.accept(value)))
                    .sizing(Sizing.expand(chipPercent), Sizing.fixed(20)));
        }

        if (pages > 1) {
            row.child(owo(button(Component.literal("◀"), () -> pageSetter.accept(Math.max(0, current - 1)))
                            .sizing(Sizing.fixed(18), Sizing.fixed(20))));
            // Content size + maxWidth: a fixed-width label wraps at 0 first in
            // OWO and would render "1" and "/2" on separate lines.
            row.child(owo(Components.label(Component.literal((current + 1) + "/" + pages))
                    .color(Color.ofArgb(MUTED))
                    .maxWidth(40)));
            row.child(owo(button(Component.literal("▶"), () -> pageSetter.accept(Math.min(pages - 1, current + 1)))
                    .sizing(Sizing.fixed(18), Sizing.fixed(20))));
        }
        parent.child(row);
    }

    private ButtonComponent facetChip(Component text, boolean selected, Runnable action) {
        ButtonComponent chip = buttonComponent(text, action);
        styleChoice(chip, selected);
        return chip;
    }

    private static String facetLabel(String label) {
        return label.length() <= 14 ? label : label.substring(0, 13) + "…";
    }

    private static Component facetLabelFor(GuiOption option) {
        return switch (option.value()) {
            case "cat:entity_types" -> tr("filter.creatures");
            case "cat:structures" -> tr("filter.structures");
            case "cat:biomes" -> tr("filter.biomes");
            case "group:terrain" -> tr("filter.terrain");
            default -> Component.literal(facetLabel(option.label()));
        };
    }

    private void updateRegistryFilter() {
        List<String> parts = new ArrayList<>();
        if (!filterCategory.isBlank()) {
            parts.add(filterCategory);
        }
        if (!filterNamespace.isBlank()) {
            parts.add("mod:" + filterNamespace);
        }
        filter = parts.isEmpty() ? "all" : String.join("|", parts);
        page = 0;
        refresh(true);
    }

    private void showCloneTemplateEditor(String sourceId) {
        scrollDetailToTop();
        detailContent.clearChildren();
        detailContent.child(Components.label(tr("editor.clone.title")).color(Color.ofArgb(TEXT)));
        Map<String, TextBoxComponent> fields = new LinkedHashMap<>();
        addText(detailContent, fields, "newId", "field.new_template_id", sourceId + "_copy");
        detailContent.child(button(tr("button.confirm_clone"), () -> {
            JsonObject data = new JsonObject();
            data.addProperty("newId", value(fields, "newId"));
            sendAction(GuiAction.TEMPLATE_CLONE, sourceId, data);
        }).sizing(Sizing.fill(100), Sizing.fixed(23)));
        detailContent.child(button(tr("button.cancel"), this::renderEmptyDetail)
                .sizing(Sizing.fill(100), Sizing.fixed(22)));
        scrollDetailToTop();
    }

    private void showDimensionEditor(String templateId) {
        FlowLayout panel = openModalPanel();
        panel.child(Components.label(tr("editor.dimension.title"))
                .color(Color.ofArgb(TEXT)));
        panel.child(Components.label(tr("editor.dimension.template", templateId))
                .color(Color.ofArgb(ACCENT)).maxWidth(310));

        FlowLayout body = Containers.verticalFlow(Sizing.fill(100), Sizing.content());
        body.gap(5);
        AdtScrollContainer<FlowLayout> bodyScroll =
                new AdtScrollContainer<>(Sizing.fill(100), Sizing.fill(100), body);
        bodyScroll.scrollbar(ScrollContainer.Scrollbar.flat(Color.ofArgb(0xA059A7FF)));
        panel.child(owo(bodyScroll).sizing(Sizing.fill(100), Sizing.expand(100)));

        Map<String, TextBoxComponent> fields = new LinkedHashMap<>();
        addText(body, fields, "dimensionId", "field.new_dimension_id", "adt:new_dimension");
        CheckboxComponent teleport = Components.checkbox(tr("toggle.teleport_on_create"));
        body.child(Components.label(tr("editor.dimension.hint"))
                .color(Color.ofArgb(MUTED)).maxWidth(310));
        body.child(owo(teleport));

        FlowLayout actions = Containers.horizontalFlow(Sizing.fill(100), Sizing.fixed(23));
        actions.gap(6);
        actions.child(button(tr("button.create"), () -> {
            JsonObject data = new JsonObject();
            data.addProperty("templateId", templateId);
            data.addProperty("teleport", teleport.selected());
            sendAction(GuiAction.DIMENSION_CREATE, value(fields, "dimensionId"), data);
            closeModal();
        }).sizing(Sizing.expand(60), Sizing.fixed(23)));
        actions.child(button(tr("button.cancel"), this::closeModal)
                .sizing(Sizing.expand(40), Sizing.fixed(23)));
        panel.child(actions);
    }

    private void showLegacyRuleEditor(String dimensionId) {
        if (detailFields.isEmpty()) {
            setStatus(tr("status.detail_unavailable"));
            return;
        }
        scrollDetailToTop();
        detailContent.clearChildren();
        detailContent.child(Components.label(tr("editor.rule.title"))
                .color(Color.ofArgb(TEXT)));
        Map<String, TextBoxComponent> fields = new LinkedHashMap<>();
        // Every value below comes from a stable machine key emitted by
        // GuiService.ruleDetail; nothing is inferred from localized labels.
        addText(detailContent, fields, "entities", "field.entities", fieldValue("entities"));
        addText(detailContent, fields, "categories", "field.categories", fieldValue("categories"));
        addText(detailContent, fields, "mode", "field.mode",
                defaultValue(fieldValue("mode"), "ALLOW"));
        addText(detailContent, fields, "maxPerChunk", "field.max_per_chunk",
                defaultValue(fieldValue("maxPerChunk"), "0"));
        addText(detailContent, fields, "maxTotal", "field.max_total",
                defaultValue(fieldValue("maxTotal"), "0"));
        addText(detailContent, fields, "fixedTime", "field.fixed_time",
                defaultValue(fieldValue("fixedTime"), "6000"));
        CheckboxComponent lockTime = Components.checkbox(tr("toggle.lock_time"));
        CheckboxComponent lockWeather = Components.checkbox(tr("toggle.lock_weather"));
        CheckboxComponent raining = Components.checkbox(tr("toggle.raining"));
        CheckboxComponent thundering = Components.checkbox(tr("toggle.thundering"));
        CheckboxComponent blockNatural = Components.checkbox(tr("toggle.block_natural"));
        CheckboxComponent blockSpawners = Components.checkbox(tr("toggle.block_spawners"));
        CheckboxComponent blockEggs = Components.checkbox(tr("toggle.block_spawn_eggs"));
        CheckboxComponent blockCommands = Components.checkbox(tr("toggle.block_commands"));
        CheckboxComponent purgeIllegal = Components.checkbox(tr("toggle.purge_illegal"));
        CheckboxComponent forceSpawn = Components.checkbox(tr("toggle.force_spawn"));
        lockTime.checked(fieldBool("lockTime"));
        lockWeather.checked(fieldBool("lockWeather"));
        raining.checked(fieldBool("raining"));
        thundering.checked(fieldBool("thundering"));
        blockNatural.checked(fieldBool("blockNatural"));
        blockSpawners.checked(fieldBool("blockSpawners"));
        blockEggs.checked(fieldBool("blockSpawnEggs"));
        blockCommands.checked(fieldBool("blockCommands"));
        purgeIllegal.checked(fieldBool("purgeIllegalOnLoad"));
        forceSpawn.checked(fieldBool("forceSpawn"));
        detailContent.child(owo(lockTime));
        detailContent.child(owo(lockWeather));
        detailContent.child(owo(raining));
        detailContent.child(owo(thundering));
        detailContent.child(owo(blockNatural));
        detailContent.child(owo(blockSpawners));
        detailContent.child(owo(blockEggs));
        detailContent.child(owo(blockCommands));
        detailContent.child(owo(purgeIllegal));
        detailContent.child(owo(forceSpawn));
        detailContent.child(button(tr("button.save_rule"), () -> {
            JsonObject data = new JsonObject();
            data.addProperty("id", dimensionId);
            data.addProperty("mode", value(fields, "mode").isBlank() ? "ALLOW"
                    : value(fields, "mode").toUpperCase(Locale.ROOT));
            data.add("entities", listJson(value(fields, "entities")));
            data.add("categories", listJson(value(fields, "categories")));
            data.addProperty("maxPerChunk", intValue(fields, "maxPerChunk", 0));
            data.addProperty("maxTotal", intValue(fields, "maxTotal", 0));
            data.addProperty("blockNatural", blockNatural.selected());
            data.addProperty("blockSpawners", blockSpawners.selected());
            data.addProperty("blockSpawnEggs", blockEggs.selected());
            data.addProperty("blockCommands", blockCommands.selected());
            data.addProperty("purgeIllegalOnLoad", purgeIllegal.selected());
            data.addProperty("forceSpawn", forceSpawn.selected());
            data.addProperty("lockTime", lockTime.selected());
            data.addProperty("fixedTime", intValue(fields, "fixedTime", 6000));
            data.addProperty("lockWeather", lockWeather.selected());
            data.addProperty("raining", raining.selected());
            data.addProperty("thundering", thundering.selected());
            sendAction(GuiAction.RULE_UPDATE, dimensionId, data);
        }).sizing(Sizing.fill(100), Sizing.fixed(23)));
        detailContent.child(button(tr("button.cancel"), this::renderEmptyDetail)
                .sizing(Sizing.fill(100), Sizing.fixed(22)));
        scrollDetailToTop();
    }

    private void dangerous(GuiAction action, String target, JsonObject data) {
        long now = System.currentTimeMillis();
        String key = action.key() + ":" + target;
        Long previous = confirmations.get(key);
        if (previous == null || now - previous > 5_000L) {
            confirmations.put(key, now);
            setStatus(tr("status.confirm_danger"));
            return;
        }
        confirmations.remove(key);
        sendAction(action, target, data);
    }

    private void sendAction(GuiAction action, String target, JsonObject data) {
        int requestId = nextRequest();
        setStatus(tr("status.executing", action.key()));
        PacketDistributor.sendToServer(new ActionRequestPayload(
                requestId, action.key(), target == null ? "" : target, GSON.toJson(data)));
    }

    private void addText(FlowLayout parent, Map<String, TextBoxComponent> fields, String key,
                         String labelKey, String initial) {
        parent.child(Components.label(tr(labelKey)).color(Color.ofArgb(MUTED)));
        TextBoxComponent box = Components.textBox(Sizing.fill(100));
        box.setMaxLength(2048);
        box.text(initial == null ? "" : initial);
        owo(box).sizing(Sizing.fill(100), Sizing.fixed(20));
        fields.put(key, box);
        parent.child(owo(box));
    }

    private String fieldValue(String key) {
        for (GuiField field : detailFields) {
            if (field.key().equalsIgnoreCase(key)) {
                return field.value();
            }
        }
        return "";
    }

    private boolean fieldBool(String key) {
        return Boolean.parseBoolean(fieldValue(key));
    }

    private int nextRequest() {
        return requestBase + (++requestCounter);
    }

    private void setStatus(Component value) {
        status = value;
        if (statusLabel != null) {
            statusLabel.text(value);
        }
    }

    private static String value(Map<String, TextBoxComponent> fields, String key) {
        TextBoxComponent box = fields.get(key);
        return box == null ? "" : box.getValue().trim();
    }

    private static io.wispforest.owo.ui.core.Component owo(Object component) {
        return (io.wispforest.owo.ui.core.Component) component;
    }

    private static String defaultValue(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    private static long longValue(Map<String, TextBoxComponent> fields, String key, long fallback) {
        try {
            return Long.parseLong(value(fields, key));
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static int intValue(Map<String, TextBoxComponent> fields, String key, int fallback) {
        try {
            return Integer.parseInt(value(fields, key));
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private static List<String> list(String value) {
        if (value == null || value.isBlank()) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (String part : value.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                result.add(trimmed);
            }
        }
        return List.copyOf(result);
    }

    private static com.google.gson.JsonElement listJson(String value) {
        return GSON.toJsonTree(list(value));
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("gui.adtmanagement." + key, args);
    }

    private static Component viewLabel(GuiView value) {
        return Component.translatable("gui.adtmanagement.view." + value.id() + ".label");
    }

    private static Component viewDescription(GuiView value) {
        return Component.translatable("gui.adtmanagement.view." + value.id() + ".description");
    }

    @Override
    public void removed() {
        OptionRequestController.clear();
        picker = null;
        super.removed();
    }

}

