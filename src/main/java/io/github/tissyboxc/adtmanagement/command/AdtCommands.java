package io.github.tissyboxc.adtmanagement.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import io.github.tissyboxc.adtmanagement.ADTManagement;
import io.github.tissyboxc.adtmanagement.core.AdtResult;
import io.github.tissyboxc.adtmanagement.core.AdtServices;
import io.github.tissyboxc.adtmanagement.gui.GuiService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;

/**
 * Registers the complete /adt command tree on the server dispatcher. Commands
 * call the same service layer as the GUI and never duplicate domain logic.
 */
public final class AdtCommands {
    private final AdtServices services;

    private AdtCommands(AdtServices services) {
        this.services = services;
    }

    public static void register(
            CommandDispatcher<CommandSourceStack> dispatcher,
            AdtServices services
    ) {
        AdtCommands commands = new AdtCommands(services);
        dispatcher.register(commands.build());
    }

    private LiteralArgumentBuilder<CommandSourceStack> build() {
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal("adt")
                .executes(context -> help(context.getSource()))
                .then(Commands.literal("help")
                        .executes(context -> help(context.getSource())))
                .then(gui())
                .then(new ScanCommand(services).build())
                .then(new TemplateCommand(services).build())
                .then(new DimensionCommand(services).build())
                .then(new RuleCommand(services).build())
                .then(new RegistryCommand().build())
                .then(new AuditCommand().build());
        return root;
    }

    private LiteralArgumentBuilder<CommandSourceStack> gui() {
        return Commands.literal("gui")
                .executes(context -> openGui(context.getSource(), "dashboard"))
                .then(Commands.argument("view", StringArgumentType.word())
                        .suggests((context, builder) -> {
                            CommandSuggestions.complete(
                                            builder.getRemaining(),
                                            CommandSuggestions.GUI_VIEWS)
                                    .forEach(builder::suggest);
                            return builder.buildFuture();
                        })
                        .executes(context -> openGui(
                                context.getSource(),
                                StringArgumentType.getString(context, "view"))));
    }

    private int openGui(CommandSourceStack source, String view)
            throws CommandSyntaxException {
        CommandSupport.requireWrite(source);
        ServerPlayer player = source.getEntity() instanceof ServerPlayer value ? value : null;
        if (player == null) {
            throw CommandSupport.error("adt.error.player_required",
                    "GUI 只能发送给玩家；控制台请使用其它命令",
                    "The GUI can only be opened for a player; use the other commands from console");
        }
        String normalized = view == null ? "dashboard" : view.trim().toLowerCase(Locale.ROOT);
        if (!CommandSuggestions.GUI_VIEWS.contains(normalized)) {
            throw CommandSupport.error("adt.error.invalid_gui_view",
                    "未知 GUI 页面：" + view + "（可用：" + String.join(", ",
                            CommandSuggestions.GUI_VIEWS) + "）",
                    "Unknown GUI view: " + view + " (available: "
                            + String.join(", ", CommandSuggestions.GUI_VIEWS) + ")");
        }
        GuiService gui = ADTManagement.guiService();
        if (gui == null) {
            throw CommandSupport.error("adt.error.gui_not_ready",
                    "GUI 服务尚未就绪", "The GUI service is not ready");
        }
        AdtResult<String> result = gui.open(player, normalized);
        if (result.isFailure()) {
            throw CommandSupport.serviceError(result);
        }
        CommandSupport.audit(source, "GUI_OPEN", normalized, true,
                "player=" + player.getGameProfile().getName());
        return CommandSupport.success(source, "adt.ok.gui_opened",
                "已向 " + player.getGameProfile().getName() + " 发送 GUI 打开数据包：" + normalized,
                "Sent GUI open payload to " + player.getGameProfile().getName() + ": " + normalized);
    }

    private int help(CommandSourceStack source) {
        List<String> lines = new ArrayList<>();
        lines.add("/adt gui [view]  - open GUI: dashboard|registry|templates|dimensions|rules|audit|scan");
        lines.add("/adt scan [--mod <namespace>] [--category <registryId>] [--json]");
        lines.add("/adt scan list");
        lines.add("/adt template list|show <id>|create <id> <biome> [--generator noise|flat|void|layered|custom_hell] [--noise-settings <id>] [--dimension-type <id>] [--seed <n>] [--biome-mode fixed|checkerboard]|from-player <id>");
        lines.add("  layered: --hell-preset | --layer-floor|ceiling|border <block> --layer-fluid <fluid>");
        lines.add("           --layer-floor-y|ceiling-y <y|auto> --layer-liquid-y <y|none>");
        lines.add("           --layer-fill <block> <fromY> <toY> (repeatable) --layer-fill-clear");
        lines.add("           --layer-ore <block> <veins> <size> <minY> <maxY> (repeatable)");
        lines.add("  forced content: --force-spawn --spawn <entity> --force-structures --structure <id>");
        lines.add("                  --no-force-spawn --no-force-structures");
        lines.add("/adt template clone <source> <destination>|delete <id>|validate <id>");
        lines.add("/adt template export <id> [file]|import <id> <json>");
        lines.add("/adt dimension list|show <id>|create <id> from <template>");
        lines.add("/adt dimension delete <id> [--data]|tp <id> [player]|purge <id>");
        lines.add("/adt rule show <dimension>|set <dimension> <options>");
        lines.add("/adt rule template show|set <template> <options>  (before creating the dimension)");
        lines.add("  options: --mode whitelist|blacklist|off (ALLOW|DENY|ALL) --entity <id> --category <name>");
        lines.add("           --whitelist --blacklist --unrestricted");
        lines.add("           --remove-entity <id> --remove-category <name> --enable|--disable");
        lines.add("           --max-per-chunk <n> --max-total <n> --block-natural|--unblock-natural");
        lines.add("           --block-spawners|--unblock-spawners --block-spawn-eggs|--unblock-spawn-eggs");
        lines.add("           --block-commands|--unblock-commands --purge-on-load|--no-purge");
        lines.add("           --clear-entities --clear-categories --reset");
        lines.add("/adt registry list [filter] [page]|show <id>");
        lines.add("/adt audit|audit tail <n>");
        lines.add("Writes require permission level 2. 写操作需要权限等级 2。");
        return CommandSupport.success(source, "adt.ok.help",
                "ADT Management 指令", "ADT Management commands", lines);
    }
}
