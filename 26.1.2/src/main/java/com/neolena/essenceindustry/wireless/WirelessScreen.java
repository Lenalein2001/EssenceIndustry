package com.neolena.essenceindustry.wireless;

import com.neolena.essenceindustry.wireless.WirelessView.Row;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/** The server owns every edit. Only the visible page and rate history live on the client. */
final class WirelessScreen extends Screen {
    private static final int W = 196, H = 188;
    private static final Identifier ART = Identifier.fromNamespaceAndPath("essenceindustry", "textures/gui/wireless.png");
    private static final int PANEL = 0xe912151a, WELL = 0xff0d1014, LINE = 0xff383e46;
    private static final int HOVER = 0xff373f49, SELECTED = 0xff29343c, BUTTON = 0xff333940;
    private static final int TEXT = 0xfff0f3f6, MUTED = 0xffafb8c3, INACTIVE = 0xff8a94a0, DISABLED = 0xff24282e;
    private static final int AMBER = 0xffffc875, CYAN = 0xff8cd8ff;
    private static final int[] COLORS = {0x45dcca, 0x49b8ff, 0x887aff, 0xc077fc, 0xff81bd,
            0xff755c, 0xffbc50, 0xb9df62, 0x60de8a, 0xeee7ff};
    private static final Component[] SLOTS = {tr("hotbar", "Hotbar"), tr("main", "Inventory"),
            tr("armor", "Armor"), tr("offhand", "Offhand")};
    private static final Component[] SIGNAL = {tr("always", "Always on"), tr("high", "High signal"), tr("low", "Low signal")};
    private static final int NODE = 0, NETWORKS = 1, CHARGE = 2, NODES = 3, FLOW = 4,
            ACCESS = 5, SETTINGS = 6, CREATE = 7, MEMBER = 8;
    private static final Component[] TABS = {tr("home", "Home"), tr("networks", "Networks"),
            tr("charging", "Wireless charging"), tr("connections", "Connections"),
            tr("statistics", "Statistics"), tr("people", "Members"),
            tr("network_settings", "Network settings"), tr("new_network", "Create network")};
    private final String local;
    private int chargeMask, priorLimit, createColor = COLORS[0];
    private String limitNode;
    private boolean chargeEdited;
    private String draftNode, draftLabel, draftPriority, draftLimit;
    private final ItemStack collectorIcon = new ItemStack(Wireless.COLLECTOR.get());
    private final ItemStack supplierIcon = new ItemStack(Wireless.NODE.get());
    private String member = "";
    private boolean confirmTransfer;
    private WirelessView view;
    private int x, y, section, choicePage, memberPage;
    private String filter = "", networkFilter = "", newName = "", guest = "";
    private String notice = "", pendingNode;
    private long noticeUntil, lastSample;
    private final long[] received = new long[41], delivered = new long[41];
    private int samples;
    private final List<Runnable> refreshers = new ArrayList<>();
    private int searchDelay;
    private Entry search, label, priority, limit, rename, playerName;
    private List<WirelessView.Choice> matches = List.of();

    private WirelessScreen(WirelessView initial) {
        super(tr("title", "Wireless power"));
        local = initial.selected().id();
        accept(initial);
    }

    static void show(WirelessView view) {
        var client = Minecraft.getInstance();
        if (client.screen instanceof WirelessScreen screen && screen.view.session().equals(view.session())) {
            screen.accept(view);
        } else if (client.player != null) {
            client.setScreen(new WirelessScreen(view));
        }
    }

    static void update(WirelessView view) {
        if (Minecraft.getInstance().screen instanceof WirelessScreen screen && screen.view.session().equals(view.session())) {
            screen.accept(view);
        }
    }

    static void dismiss() {
        var client = Minecraft.getInstance();
        if (client.screen instanceof WirelessScreen) client.setScreen(null);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override public void removed() {
        if (minecraft.getConnection() != null) send("close", "", "");
        super.removed();
    }

    private void send(String action, String target, String value) {
        Wireless.send(view.session(), action, target, value);
    }

    private void edit(String action, String value) {
        if (view.selected().editable()) send(action, view.selected().id(), value);
    }

    private static Component tr(String key, String english, Object... args) {
        return Component.translatableWithFallback("gui.essenceindustry.wireless." + key, english, args);
    }

    private void note(String message) {
        notice = message;
        noticeUntil = System.nanoTime() + 3_000_000_000L;
    }

    private boolean remote() { return !local.equals(view.selected().id()); }

    private boolean dashboard() {
        return section == NODE && !remote() && (view.controller() || view.storage());
    }

    private boolean available(int page) {
        if (page == NODE || page == NETWORKS) return true;
        if (!view.controller()) return false;
        return page == CREATE || !view.network().isEmpty();
    }

    private void accept(WirelessView next) {
        var old = view;
        view = next;
        boolean switched = old == null || !old.network().equals(next.network());
        boolean selected = old == null || !old.selected().id().equals(next.selected().id());
        if (switched || !chargeEdited || !next.canCharge() || next.charging() == chargeMask) {
            chargeMask = next.charging();
            chargeEdited = false;
        }
        if (switched) {
            samples = choicePage = memberPage = searchDelay = 0;
            filter = networkFilter = guest = newName = "";
            lastSample = 0;
        }
        long now = System.nanoTime();
        if (next.controller() && (samples == 0 || now - lastSample >= 450_000_000L)) {
            if (samples == received.length) {
                System.arraycopy(received, 1, received, 0, samples - 1);
                System.arraycopy(delivered, 1, delivered, 0, samples - 1);
                samples--;
            }
            received[samples] = next.input();
            delivered[samples++] = next.output();
            lastSample = now;
        }
        if (!next.message().isBlank()) note(next.message());
        if (old != null && !switched && !old.members().equals(next.members()) && section == ACCESS && old.manager() && view.manager()) {
            if (next.members().stream().anyMatch(guest::equalsIgnoreCase)) {
                guest = "";
                playerName.setValue("");
            }
        }
        if (old == null) return;
        if (switched || selected || old.admin() != next.admin() || old.manager() != next.manager() || old.canCharge() != next.canCharge()
                || (section == MEMBER && !next.members().contains(member)) || old.selected().editable() != next.selected().editable()) {
            confirmTransfer = false;
            if (switched || selected || !available(section)) {
                section = NODE;
                draftNode = null;
            }
            if (section == MEMBER) section = ACCESS;
            pendingNode = null;
            rebuildWidgets();
            return;
        }
        if (section == NODE && label != null) {
            label.sync(next.selected().label());
            priority.sync(Integer.toString(next.selected().priority()));
            limit.sync(Integer.toString(next.selected().limit()));
        }
        if (section == NETWORKS && !old.choices().equals(next.choices())) filterChoices();
        if (section == SETTINGS && view.manager()) rename.sync(next.name());
        if (section == ACCESS) {
            memberPage = Math.min(memberPage, lastPage(next.members().size(), 4));
        }
        if (pendingNode != null && (!next.message().isBlank() || pendingNode.equals(next.selected().id()))) {
            pendingNode = null;
            tab(NODE);
        }
        refresh();
    }

    private void tab(int next) {
        if (section == next || !available(next)) return;
        if (section == NODE && label != null) {
            draftNode = view.selected().id();
            draftLabel = label.draft();
            draftPriority = priority.draft();
            draftLimit = limit.draft();
        }
        if (section == NODES && searchDelay > 0) requestPage(0);
        section = next;
        confirmTransfer = false;
        pendingNode = null;
        rebuildWidgets();
    }

    @Override protected void init() {
        x = (width - W) / 2;
        // Reserve room below the case for status and validation text at 320 x 240.
        y = (height - H + 22) / 2 - 6;
        refreshers.clear();
        label = priority = limit = null;
        int left = 8;
        for (int i = 0; i < TABS.length; i++) {
            if (!available(i)) continue;
            int index = i;
            var tab = button(i == CREATE ? W-28 : left, -24, 20, 20, TABS[i], () -> tab(index));
            tab.icon = i;
            tab.chosen = (section == MEMBER ? ACCESS : section) == i;
            tab.tip(TABS[i]);
            left += 22;
        }
        boolean wide = section == NODE && !dashboard();
        var header = button(wide ? 12 : 106, 6, wide ? W-24 : W-118, 16, TABS[NETWORKS], () -> tab(NETWORKS));
        header.header = true;
        refreshers.add(() -> {
            header.caption(Component.literal(TABS[NETWORKS].getString() + " • " + view.name()));
            header.tip(Component.literal(view.name() + "\n" + TABS[NETWORKS].getString()));
        });
        switch (section) {
            case NODE -> {
                if (dashboard()) dashboardControls();
                else nodeControls();
            }
            case NETWORKS -> networkControls();
            case CHARGE -> chargeControls();
            case NODES -> nodeList();
            case FLOW -> button(109, 161, 75, 17, tr("clear", "Clear graph"), () -> samples = 0);
            case ACCESS -> accessControls();
            case SETTINGS -> settingsControls(false);
            case CREATE -> settingsControls(true);
            case MEMBER -> memberControls();
        }
        refresh();
    }

    private void refresh() {
        for (var updater : refreshers) updater.run();
        if (getFocused() instanceof Button b && (!b.visible || !b.active)) clearFocus();
    }

    private void select(String id) {
        if (id.equals(view.selected().id()) || (id.isEmpty() && !remote())) { tab(NODE); return; }
        pendingNode = id.isEmpty() ? local : id;
        send("select", id, "");
    }

    private void dashboardControls() {
        if (!view.network().isEmpty() && view.controller()) {
            button(12, 161, 84, 17, TABS[NODES], () -> tab(NODES)).primary = true;
            button(100, 161, 84, 17, TABS[FLOW], () -> tab(FLOW));
        }
    }

    private void nodeControls() {
        var row = view.selected();
        boolean edit = row.editable();
        label = field(82, 29, 102, 32, tr("name", "Node name"), row.label(), this::saveRates);
        priority = field(82, 48, 102, 4, tr("priority", "Priority"), Integer.toString(row.priority()), this::saveRates);
        priority.setFilter(v -> v.matches("-?[0-9]{0,3}"));
        limit = field(82, 67, 102, 10, tr("limit", "Limit (FE/t)"), Integer.toString(row.limit()), this::saveRates);
        limit.setFilter(v -> v.matches("[0-9]{0,10}"));
        label.active = priority.active = limit.active = edit;
        if (row.id().equals(draftNode)) {
            if (draftLabel != null) label.setValue(draftLabel);
            if (draftPriority != null) priority.setValue(draftPriority);
            if (draftLimit != null) limit.setValue(draftLimit);
            draftNode = null;
        }
        if (!row.id().equals(limitNode)) {
            limitNode = row.id();
            priorLimit = row.limit() == 0 ? 1_000_000 : row.limit();
        }
        var unlimited = button(128, 117, 56, 15, Component.empty(), () -> {
            if ("0".equals(limit.value())) limit.setValue(Integer.toString(priorLimit));
            else {
                try { priorLimit = Math.max(1, Integer.parseInt(limit.value())); }
                catch (NumberFormatException ignored) { priorLimit = 1_000_000; }
                limit.setValue("0");
            }
            refresh();
        });
        unlimited.active = edit;
        unlimited.toggle = true;
        refreshers.add(() -> {
            unlimited.chosen = "0".equals(limit.value());
            unlimited.caption(unlimited.chosen ? tr("on", "On") : tr("off", "Off"));
        });
        label.setResponder(v -> refresh());
        priority.setResponder(v -> refresh());
        limit.setResponder(v -> refresh());
        var redstone = button(82, 136, 102, 16, Component.empty(),
                () -> edit("redstone", Integer.toString((view.selected().redstone() + 1) % 3)));
        redstone.active = edit;
        redstone.tip(tr("signal_help", "Choose when this node runs based on its redstone signal."));
        refreshers.add(() -> redstone.caption(SIGNAL[view.selected().redstone()]));
        if (remote()) button(64, 161, 46, 17, tr("local_short", "Local"), () -> select(""));
        var copy = button(12, 161, 22, 17, tr("copy_short", "Copy"), () -> edit("copy", "")).tip(
                tr("copy_help", "Copy priority, limit and redstone settings."));
        var paste = button(37, 161, 22, 17, tr("paste_short", "Paste"), () -> edit("paste", "")).tip(
                tr("paste_help", "Apply copied settings to this node."));
        copy.active = paste.active = edit;
        copy.symbol = 12;
        paste.symbol = 13;
        var save = button(116, 161, 68, 17, tr("apply_short", "Apply"), this::saveRates);
        save.primary = true;
        refreshers.add(() -> save.active = edit && (!label.value().equals(view.selected().label())
                || !priority.value().equals(Integer.toString(view.selected().priority()))
                || !limit.value().equals(Integer.toString(view.selected().limit()))));
    }

    private void saveRates() {
        try {
            int p = Integer.parseInt(priority.value());
            int n = Integer.parseInt(limit.value());
            if (p < -100 || p > 100 || n < 0) throw new NumberFormatException();
            if (!label.value().equals(view.selected().label())) edit("label", label.value());
            label.saved();
            if (p != view.selected().priority()) edit("priority", Integer.toString(p));
            if (n != view.selected().limit()) edit("limit", Integer.toString(n));
            priority.saved();
            limit.saved();
            clearFocus();
        } catch (NumberFormatException e) {
            note(tr("invalid", "Priority -100 to 100. Limit 0 to 2,147,483,647 FE/t.").getString());
        }
    }

    private void requestPage(int page) {
        searchDelay = 0;
        send("page", Integer.toString(page), filter);
    }

    @Override public void tick() {
        super.tick();
        if (searchDelay > 0 && --searchDelay == 0) requestPage(0);
    }

    private void chargeControls() {
        if (!view.canCharge()) {
            button(34, 114, 128, 17, view.network().isEmpty() ? TABS[NETWORKS] : TABS[ACCESS],
                    () -> tab(view.network().isEmpty() ? NETWORKS : ACCESS));
            return;
        }
        chargeGroup(2, 17, 26, 72, 30);
        chargeGroup(3, 107, 26, 72, 30);
        chargeGroup(1, 17, 59, 162, 66);
        chargeGroup(0, 17, 128, 162, 30);
        var off = button(12, 161, 87, 17, tr("disable", "Turn all off"), () -> {
            chargeMask = 0;
            chargeEdited = true;
            refresh();
        });
        var apply = button(116, 161, 68, 17, tr("apply_short", "Apply"),
                () -> send("charge", view.network(), Integer.toString(chargeMask)));
        apply.primary = true;
        refreshers.add(() -> {
            off.active = chargeMask != 0;
            apply.active = chargeMask != view.charging();
        });
    }

    private void chargeGroup(int i, int left, int top, int span, int height) {
        int mask = 1 << i;
        var option = button(left, top, span, height, SLOTS[i], () -> {
            chargeMask ^= mask;
            chargeEdited = chargeMask != view.charging();
            refresh();
        });
        option.slot = i;
        option.slotHelp = switch (i) {
            case 0 -> tr("bar_tip", "Charge items in your nine hotbar slots.");
            case 1 -> tr("bag_tip", "Charge items in your main inventory, excluding the hotbar.");
            case 2 -> tr("armor_tip", "Charge items in your four armor slots.");
            default -> tr("hand_tip", "Charge the item in your offhand.");
        };
        refreshers.add(() -> {
            option.chosen = (chargeMask & mask) != 0;
            option.caption(tr(option.chosen ? "slot_on" : "slot_off",
                    option.chosen ? "%s: on" : "%s: off", SLOTS[i]));
        });
    }

    private void nodeList() {
        search = field(12, 31, 94, 48, tr("filter", "Find a node"), filter, () -> requestPage(0));
        search.setResponder(value -> { filter = value; searchDelay = 5; });
        button(109, 31, 36, 15, tr("clear_filter", "Clear"), () -> { search.setValue(""); requestPage(0); });
        button(148, 31, 36, 15, tr("local_short", "Local"), () -> select(""));
        for (int i = 0; i < 5; i++) {
            int index = i;
            var b = button(12, 50 + i * 21, W-24, 20, Component.empty(), () -> select(view.rows().get(index).id()));
            b.row = i;
            refreshers.add(() -> {
                b.visible = index < view.rows().size();
                if (b.visible) {
                    var r = view.rows().get(index);
                    b.caption(Component.literal(r.label() + " • " + r.location() + " • " + r.status()));
                    long rate = r.collector() ? r.input() : r.output();
                    String detail = (font.width(r.label()) > W-58-font.width(transferText(rate,r.collector())) ? r.label()+"\n" : "")
                            + (font.width(r.location()) > W-52 ? r.location()+"\n" : "");
                    b.tip(Component.literal(detail + r.status() + "\n"
                            + sign(rate, r.collector()) + String.format(Locale.ROOT, "%,d FE/t", rate)));
                    b.chosen = r.id().equals(view.selected().id());
                }
            });
        }
        var previous = button(12, 161, 44, 17, tr("prev", "Prev"), () -> requestPage(view.page() - 1));
        var next = button(140, 161, 44, 17, tr("next", "Next"), () -> requestPage(view.page() + 1));
        refreshers.add(() -> {
            previous.visible = next.visible = view.total() > 5;
            previous.active = view.page() > 0;
            next.active = view.page() < lastPage(view.total(), 5);
        });
    }

    private static int lastPage(int count, int size) { return Math.max(0, (count - 1) / size); }

    private void filterChoices() {
        String needle = networkFilter.toLowerCase(Locale.ROOT).strip();
        matches = view.choices().stream().filter(c -> c.name().toLowerCase(Locale.ROOT).contains(needle)).toList();
        choicePage = Math.min(choicePage, lastPage(matches.size(), 4));
    }

    private void networkControls() {
        filterChoices();
        var find = field(12, 31, W-24, 32, tr("find_network", "Search networks"), networkFilter, () -> {});
        find.setResponder(v -> { networkFilter = v; choicePage = 0; filterChoices(); refresh(); });
        localPages(12, 161, () -> choicePage, p -> choicePage = p, () -> matches.size());
        for (int i = 0; i < 4; i++) {
            int slot = i;
            var b = button(12, 50 + 22 * i, W-24, 20, Component.empty(),
                    () -> send("join", matches.get(4 * choicePage + slot).id(), ""));
            b.choice = i;
            refreshers.add(() -> {
                int index = 4 * choicePage + slot;
                b.visible = index < matches.size();
                if (b.visible) {
                    var choice = matches.get(index);
                    b.chosen = choice.id().equals(view.network());
                    b.active = !b.chosen;
                    b.caption(tr(b.chosen ? "current" : "join", b.chosen ? "Current • %s" : "Join %s", choice.name()));
                    if (matches.stream().anyMatch(other -> !other.id().equals(choice.id())
                            && other.name().equalsIgnoreCase(choice.name())))
                        b.tip(Component.literal(choice.name()+"\n"+choice.id()));
                    else if (font.width(choice.name()) > W-67) b.tip(Component.literal(choice.name()));
                    else b.clearTip();
                }
            });
        }
    }

    private void localPages(int left, int top, java.util.function.IntSupplier page, java.util.function.IntConsumer change,
                            java.util.function.IntSupplier count) {
        var prev = button(left, top, 30, 17, Component.literal("<"), () -> { change.accept(page.getAsInt()-1); refresh(); });
        var next = button(left+142, top, 30, 17, Component.literal(">"), () -> { change.accept(page.getAsInt()+1); refresh(); });
        prev.tip(tr("prev", "Prev"));
        next.tip(tr("next", "Next"));
        refreshers.add(() -> {
            prev.visible = next.visible = count.getAsInt() > 4;
            prev.active = page.getAsInt() > 0;
            next.active = page.getAsInt() < lastPage(count.getAsInt(), 4);
        });
    }

    private void manage(String action, String value) {
        send(action, view.network(), value);
    }

    private void settingsControls(boolean create) {
        if (!create && !view.manager()) return;
        if (create) {
            var name = field(12, 46, W-24, 32, tr("new_name", "Network name"), newName, this::createNetwork);
            name.setResponder(v -> { newName = v; refresh(); });
            var add = button(74, 161, 110, 17, tr("new_network", "Create network"), name::submit);
            add.primary = true;
            refreshers.add(() -> add.active = !newName.isBlank());
        } else {
            rename = field(12, 46, 109, 32, tr("network_name", "Network name"), view.name(),
                    () -> { if (!rename.value().isBlank()) { manage("rename", rename.value()); rename.saved(); } });
            button(125, 46, 59, 15, tr("rename", "Rename"), rename::submit);
            if (view.admin()) {
                var visibility = button(112, 130, 72, 17, Component.empty(),
                        () -> manage("open", Boolean.toString(!view.open())));
                refreshers.add(() -> {
                    visibility.caption(view.open() ? tr("public", "Public") : tr("private", "Private"));
                    visibility.tip(view.open() ? tr("private_help", "Make this network private. Uninvited nodes will disconnect.")
                            : tr("public_help", "Let everyone connect nodes and use this network’s power."));
                });
            }
        }
        for (int i = 0; i < COLORS.length; i++) {
            int rgb = COLORS[i];
            var swatch = button(13 + i * 17, 86, 17, 17,
                    Component.literal(String.format(Locale.ROOT, "#%06X", rgb)), () -> {
                        if (create) createColor = rgb;
                        else manage("color", Integer.toString(rgb));
                    });
            swatch.swatch = rgb;
        }
    }

    private void createNetwork() {
        if (!newName.isBlank()) send("create", Integer.toString(createColor), newName);
    }

    private void accessControls() {
        if (!view.manager()) return;
        playerName = field(12, 50, 108, 16, tr("player", "Online player"), guest, this::invite);
        playerName.setResponder(v -> { guest = v; refresh(); });
        var add = button(124, 50, 60, 15, tr("invite", "Invite"), playerName::submit);
        refreshers.add(() -> add.active = !guest.isBlank());
        localPages(12, 161, () -> memberPage, p -> memberPage = p, () -> view.members().size());
        for (int i = 0; i < 4; i++) {
            int slot = i;
            var b = button(12, 70 + i * 21, W-24, 20, Component.empty(), () -> {
                member = view.members().get(4 * memberPage + slot);
                tab(MEMBER);
            });
            b.person = i;
            refreshers.add(() -> {
                int index = 4 * memberPage + slot;
                b.visible = index < view.members().size();
                if (b.visible) {
                    var name = view.members().get(index);
                    b.caption(Component.literal(name + " • " + role(name)));
                    b.active = view.admin() || !view.managers().contains(name);
                }
            });
        }
    }

    private String role(String name) {
        return view.managers().contains(name) ? tr("manager", "Manager").getString() : tr("member", "Member").getString();
    }

    private void memberControls() {
        if (confirmTransfer) {
            button(12, 161, 54, 17, tr("cancel", "Cancel"), () -> { confirmTransfer = false; rebuildWidgets(); });
            var confirm = button(70, 161, 114, 17, tr("confirm", "Confirm transfer"), () -> {
                manage("transfer", member);
                tab(ACCESS);
            });
            confirm.tint = AMBER;
            return;
        }
        if (view.admin()) {
            var role = button(24, 81, 148, 19, Component.empty(), () -> manage("manager", member));
            refreshers.add(() -> role.caption(view.managers().contains(member)
                    ? tr("demote", "Change to member") : tr("promote", "Make manager")));
            button(24, 105, 148, 19, tr("transfer", "Transfer ownership..."),
                    () -> { confirmTransfer = true; rebuildWidgets(); });
        }
        var remove = button(24, 129, 148, 19, tr("remove", "Remove from network"), () -> {
            manage("remove", member);
            tab(ACCESS);
        });
        remove.tint = AMBER;
        button(16, 161, 164, 17, tr("back_members", "Back to members"), () -> tab(ACCESS));
    }

    private void invite() {
        if (!guest.isBlank()) manage("invite", guest);
    }

    private Entry field(int left, int top, int span, int length, Component hint, String initial, Runnable action) {
        return addRenderableWidget(new Entry(x + left, y + top, span, length, hint, initial, action));
    }

    private final class Entry extends EditBox {
        final Runnable action;
        private String acknowledged;

        Entry(int left, int top, int span, int length, Component hint, String initial, Runnable action) {
            super(WirelessScreen.this.font, left + 5, top + 4, span - 10, 9, hint);
            setBordered(false);
            this.action = action;
            setMaxLength(length);
            setHint(hint.copy().withColor(MUTED));
            setTextShadow(false);
            setTextColor(TEXT);
            setValue(initial);
            saved();
        }

        @Override public void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) {
            int l = getX()-5, t = getY()-4, w = getWidth()+10;
            int edge = isFocused() ? accent() : isHoveredOrFocused() ? MUTED : LINE;
            if (section == NODE) {
                w += l-(x+12);
                l = x+12;
                g.fill(l,t,l+w,t+15,WELL);
                g.outline(l,t,w,15,isFocused() || isHoveredOrFocused() ? edge : shaded(accent(),0.42f));
                Component title = this == label ? tr("name","Node name")
                        : this == priority ? tr("priority","Priority") : tr("limit","Limit (FE/t)");
                draw(g,title.getString(),l+5,t+4,65,MUTED);
            } else {
                g.fill(l,t,l+w,t+15,WELL);
                g.fill(l,t+14,l+w,t+15,edge);
            }
            if (section == NODE && this == label && !isFocused() && !value().isEmpty()) {
                draw(g,value(),getX(),getY(),getWidth(),TEXT);
                return;
            }
            if (section == NODE && this == limit && !isFocused() && !value().isEmpty()) {
                try {
                    int rate = Integer.parseInt(value());
                    String shown = rate == 0 ? tr("no_limit","Unlimited").getString()
                            : String.format(Locale.ROOT,"%,d",rate);
                    draw(g,shown,getX(),getY(),getWidth(),rate == 0 ? accent() : TEXT);
                    return;
                } catch (NumberFormatException ignored) {
                    // Keep the original text visible so an out-of-range value can be corrected.
                }
            }
            super.extractWidgetRenderState(g,mx,my,dt);
        }

        @Override public boolean isMouseOver(double mx, double my) {
            return visible && active && mx >= getX()-5 && mx < getX()+getWidth()+5
                    && my >= getY()-4 && my < getY()+11;
        }

        String value() { return getValue().strip(); }
        String draft() { return getValue().equals(acknowledged) ? null : getValue(); }
        void saved() { acknowledged = getValue(); }
        void sync(String latest) {
            if (latest.equals(acknowledged) || isFocused() || !getValue().equals(acknowledged)) return;
            setValue(latest);
            saved();
        }
        void submit() {
            if (active) action.run();
        }
    }

    @Override public boolean keyPressed(KeyEvent event) {
        if (event.key() == GLFW.GLFW_KEY_ESCAPE) {
            if (section == NODE && remote()) { select(""); return true; }
            if (section == MEMBER) {
                if (confirmTransfer) { confirmTransfer = false; rebuildWidgets(); }
                else tab(ACCESS);
                return true;
            }
        }
        if (getFocused() instanceof Entry field && field.canConsumeInput()) {
            if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
                field.submit();
                clearFocus();
                return true;
            }
        } else if (minecraft.options.keyInventory.matches(event)) {
            onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    private Control button(int left, int top, int span, int h, Component caption, Runnable action) {
        return addRenderableWidget(new Control(x + left, y + top, span, h, caption, action));
    }

    /** Vanilla keyboard, focus, tooltips and narration, with a shared interaction palette. */
    private final class Control extends Button {
        int person = -1, row = -1, choice = -1, swatch = -1, tint = TEXT;
        int icon = -1, symbol = -1;
        boolean chosen, header, toggle, primary;
        int slot = -1;
        Component caption;
        private Component help, slotHelp;

        Control(int left, int top, int w, int h, Component title, Runnable action) {
            super(left, top, w, h, title, b -> action.run(), DEFAULT_NARRATION);
            caption = title;
        }

        void caption(Component next) {
            if (!caption.equals(next)) {
                caption = next;
                setMessage(next);
            }
        }

        Control tip(Component value) {
            if (!value.equals(help)) {
                help = value;
                setTooltip(Tooltip.create(value));
            }
            return this;
        }

        void clearTip() {
            if (help != null) {
                help = null;
                setTooltip(null);
            }
        }

        @Override protected void extractContents(GuiGraphicsExtractor g, int mx, int my, float partialTick) {
            int l = getX(), t = getY(), w = getWidth(), h = getHeight();
            boolean hot = active && isHoveredOrFocused();
            int accent = header ? readable(view.color()) : accent();
            if (icon >= 0) {
                int ink = hot ? TEXT : chosen ? accent : MUTED;
                frame(g,l,t,w,h,hot ? HOVER : PANEL,chosen || hot ? ink : 0xff68737e);
                glyph(g,icon,l+2,t+2,ink);
                return;
            }
            if (header) {
                boolean wide = section == NODE && !dashboard();
                if (wide) frame(g,l,t,w,h,hot ? HOVER : WELL,hot ? TEXT : shaded(accent,0.64f));
                else if (hot) g.fill(l,t,l+w,t+h,HOVER);
                String network = fit(view.name(),w-(wide ? 40 : 28));
                int start = wide ? l+(w-font.width(network))/2 : l+w-17-font.width(network);
                if (wide) glyph(g,1,l+2,t,accent);
                else g.fill(start-9,t+5,start-3,t+11,0xff000000|view.color());
                draw(g,network,start,t+4,w-28,hot || wide ? TEXT : accent);
                glyph(g,15,l+w-16,t,MUTED);
                return;
            }
            if (swatch >= 0) {
                boolean current = (section == CREATE ? createColor : view.color()) == swatch;
                g.fill(l+2,t+2,l+w-2,t+h-2,0xff000000 | swatch);
                if (current || hot) g.outline(l,t,w,h,hot ? TEXT : accent);
                if (current) mark(g,l+(w-8)/2,t+(h-7)/2,WELL);
                return;
            }
            if (slot >= 0) {
                if (hot && (my < t+11 || isFocused()) && System.nanoTime() >= noticeUntil)
                    footer(g,slotHelp.getString(),TEXT);
                inventory(g,slot,l,t,w,h,chosen,hot,accent);
                return;
            }
            if (row >= 0 || choice >= 0 || person >= 0) {
                if (hot || chosen) g.fill(l,t,l+w,t+h,hot ? HOVER : SELECTED);
                if (chosen) g.fill(l,t,l+2,t+h,accent);
            } else if (!toggle && symbol < 0) {
                g.fill(l,t,l+w,t+h,!active ? DISABLED : hot ? HOVER : primary ? accent : BUTTON);
                if (hot) g.outline(l,t,w,h,accent);
            }
            if (person >= 0) {
                String name = view.members().get(4*memberPage+person);
                glyph(g,view.managers().contains(name) ? 11 : 10,l+2,t+2,MUTED);
                draw(g,name,l+22,t+6,w-88,TEXT);
                right(g,role(name)+(active ? " >" : ""),l+w-5,t+6,60,MUTED);
            } else if (row >= 0) {
                Row r = view.rows().get(row);
                g.item(r.collector() ? collectorIcon : supplierIcon,l+4,t+2);
                long rate = r.collector() ? r.input() : r.output();
                String transfer = transferText(rate,r.collector());
                draw(g,r.label(),l+24,t+1,w-34-font.width(transfer),TEXT);
                right(g,transfer,l+w-4,t+1,76,
                        rate == 0 ? MUTED : r.collector() ? AMBER : CYAN);
                draw(g,r.location(),l+24,t+11,w-28,MUTED);
            } else if (choice >= 0) {
                var network = matches.get(4*choicePage+choice);
                g.fill(l+6,t+6,l+14,t+14,0xff000000|network.color());
                draw(g,network.name(),l+21,t+6,w-43,TEXT);
                if (chosen) mark(g,l+w-15,t+6,accent);
                else right(g,">",l+w-5,t+6,12,MUTED);
            } else if (toggle) {
                if (hot) g.fill(l,t,l+w,t+h,HOVER);
                right(g,caption.getString(),l+w-29,t+4,w-31,active ? TEXT : MUTED);
                rocker(g,l+w-23,t+3,chosen,accent);
            } else if (symbol >= 0) {
                if (hot) g.fill(l,t,l+w,t+h,HOVER);
                glyph(g,symbol,l+(w-16)/2,t+(h-16)/2,!active ? LINE : hot ? accent : MUTED);
            } else {
                String title = fit(caption.getString(),w-6);
                int ink = !active ? INACTIVE : primary && !hot ? WELL : tint;
                g.text(font,title,l+(w-font.width(title))/2,t+(h-8)/2,ink,false);
            }
        }
    }

    private int accent() { return readable(section == CREATE ? createColor : view.color()); }

    private static int readable(int rgb) {
        // Imported networks may use colors outside the preset palette.
        int r = rgb >> 16 & 255, g = rgb >> 8 & 255, b = rgb & 255;
        if (r * 3 + g * 6 + b < 1200) return 0xff000000 | ((rgb & 0xfefefe) >> 1) + 0x808080;
        return 0xff000000 | rgb;
    }

    private static int shaded(int color, float factor) {
        return 0xff000000 | (int)((color >> 16 & 255)*factor) << 16
                | (int)((color >> 8 & 255)*factor) << 8 | (int)((color & 255)*factor);
    }

    private static void mark(GuiGraphicsExtractor g, int l, int t, int c) {
        for (int i=0; i<3; i++) g.fill(l+i,t+3+i,l+2+i,t+5+i,c);
        for (int i=0; i<6; i++) g.fill(l+2+i,t+5-i,l+4+i,t+7-i,c);
    }

    private static void glyph(GuiGraphicsExtractor g, int index, int l, int t, int tint) {
        g.blit(RenderPipelines.GUI_TEXTURED, ART, l,t,(index%8)*32,(index/8)*32,16,16,32,32,256,96,tint);
    }

    // Stepped corners keep one-pixel edges sharp at every GUI scale.
    private static void frame(GuiGraphicsExtractor g, int l, int t, int w, int h, int fill, int edge) {
        g.fill(l+2,t,l+w-2,t+1,edge);
        g.fill(l+2,t+h-1,l+w-2,t+h,edge);
        g.fill(l,t+2,l+1,t+h-2,edge);
        g.fill(l+w-1,t+2,l+w,t+h-2,edge);
        g.fill(l+1,t+1,l+2,t+2,edge);
        g.fill(l+w-2,t+1,l+w-1,t+2,edge);
        g.fill(l+1,t+h-2,l+2,t+h-1,edge);
        g.fill(l+w-2,t+h-2,l+w-1,t+h-1,edge);
        g.fill(l+1,t+2,l+w-1,t+h-2,fill);
        g.fill(l+2,t+1,l+w-2,t+2,fill);
        g.fill(l+2,t+h-2,l+w-2,t+h-1,fill);
    }

    private static void rocker(GuiGraphicsExtractor g, int l, int t, boolean on, int rgb) {
        g.fill(l,t+1,l+20,t+9,on ? shaded(rgb,0.42f) : BUTTON);
        int start = l+(on ? 11 : 1);
        g.fill(start,t,start+8,t+10,on ? rgb : MUTED);
    }

    private void inventory(GuiGraphicsExtractor g, int group, int l, int t, int w, int h,
                           boolean on, boolean hot, int rgb) {
        int rows = group == 1 ? 3 : 1, columns = group == 2 ? 4 : group == 3 ? 1 : 9;
        int stride = 18;
        int left = l+w-columns*stride;
        int top = t+h-rows*18;
        int ink = hot ? TEXT : on ? rgb : MUTED;
        draw(g,SLOTS[group].getString(),l,t+1,w-22,ink);
        rocker(g,l+w-20,t,on,rgb);
        var inv = minecraft.player.getInventory();
        g.fill(left-1,top-1,l+w+1,top+rows*18+1,hot ? TEXT : on ? rgb : LINE);
        for (int i=0; i<rows*columns; i++) {
            int sx = left+(i%columns)*stride, sy = top+(i/columns)*18;
            int index = switch (group) {
                case 0 -> i;
                case 1 -> 9+i;
                case 2 -> 39-i;
                default -> 40;
            };
            var stack = inv.getItem(index);
            g.fill(sx,sy,sx+stride,sy+18,LINE);
            g.fill(sx,sy,sx+stride-1,sy+17,on ? SELECTED : WELL);
            if (!stack.isEmpty()) g.item(stack,sx+(stride-16)/2,sy+1);
            else if (group == 2) glyph(g,16+i,sx+1,sy+1,INACTIVE);
        }
    }

    private String fit(String text, int space) {
        return font.width(text) <= space ? text : font.plainSubstrByWidth(text, Math.max(0, space-font.width("..."))) + "...";
    }

    private void draw(GuiGraphicsExtractor g, String text, int left, int top, int space, int color) {
        g.text(font, fit(text, space), left, top, color, false);
    }

    private void right(GuiGraphicsExtractor g, String text, int edge, int top, int space, int color) {
        String clipped = fit(text, space);
        g.text(font, clipped, edge - font.width(clipped), top, color, false);
    }

    private void line(GuiGraphicsExtractor g, Component message, int left, int top, int span, int color) {
        draw(g, message.getString(), x+left, y+top, span, color);
    }

    private void centered(GuiGraphicsExtractor g, String message, int center, int top, int span, int color) {
        String content = fit(message, span);
        g.text(font, content, x+center-font.width(content)/2, y+top, color, false);
    }

    private void box(GuiGraphicsExtractor g, int left, int top, int w, int h, int color) {
        g.fill(x+left, y+top, x+left+w, y+top+h, color);
    }

    private void hover(GuiGraphicsExtractor g, int mx, int my, int left, int top, int w, int h, String value) {
        if (mx >= x+left && mx < x+left+w && my >= y+top && my < y+top+h)
            g.setTooltipForNextFrame(font, font.split(Component.literal(value), Math.min(230, width-14)), mx, my);
    }

    private static String sign(long value, boolean incoming) {
        return value == 0 ? "" : incoming ? "+" : "-";
    }

    private static String transferText(long rate, boolean incoming) {
        return sign(rate,incoming)+amount(rate)+" FE/t";
    }

    private static String amount(long value) {
        if (value < 10_000) return Long.toString(value);
        String[] units = {"", "k", "M", "G", "T", "P", "E"};
        int index = 0;
        double number = value;
        while (number >= 1000 && index < units.length - 1) { number /= 1000.0; index++; }
        return String.format(Locale.ROOT, number < 10 ? "%.2f%s" : number < 100 ? "%.1f%s" : "%.0f%s", number, units[index]);
    }

    @Override public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float dt) {
        int accent = accent();
        frame(g,x,y,W,H,PANEL,shaded(accent,0.65f));
        if ((section != NODE || dashboard()) && section != CHARGE) box(g,12,25,W-24,1,LINE);
        if (section != CHARGE && (section != ACCESS || (view.manager() && view.members().size() > 4)))
            box(g,12,156,W-24,1,LINE);
        int page = section == MEMBER ? ACCESS : section;
        if (dashboard()) line(g,view.controller() ? tr("controller","Controller") : tr("storage","Storage"),12,10,93,TEXT);
        else if (section != NODE) draw(g,TABS[page].getString(),x+12,y+10,93,TEXT);
        switch (section) {
            case NODE -> {
                if (dashboard()) drawDashboard(g,mx,my);
                else drawNode(g,mx,my);
            }
            case NODES -> {
                if (view.rows().isEmpty()) centered(g,tr("empty","No matching nodes.").getString(),W/2,99,W-24,MUTED);
                String count = tr(view.total()==1 ? "one_node" : "node_count",
                        view.total()==1 ? "%s node" : "%s nodes",view.total()).getString();
                if (view.total() > 5) count = (view.page()+1)+" / "+(lastPage(view.total(),5)+1)+"  •  "+count;
                centered(g,count,W/2,166,view.total()>5 ? 80 : W-24,MUTED);
            }
            case FLOW -> drawFlow(g,mx,my);
            case NETWORKS -> {
                pageLabel(g,choicePage,matches.size());
                if (matches.isEmpty()) centered(g,tr("no_network","No matching networks.").getString(),W/2,92,W-24,MUTED);
                Component hint = view.controller() ? tr("join_controller","Joining moves this controller.")
                        : view.storage() ? tr("join_storage","Joining moves this storage block.")
                        : tr("local_only","Joining moves the local node.");
                centered(g,hint.getString(),W/2,matches.size()>4 ? 144 : 166,W-24,MUTED);
            }
            case CHARGE -> {
                if (!view.canCharge()) {
                    glyph(g,8,x+W/2-8,y+54,MUTED);
                    centered(g,view.network().isEmpty() ? tr("no_link","This node is disconnected.").getString()
                            : tr("invite_only","Invitation required").getString(),W/2,84,W-24,AMBER);
                }
            }
            case ACCESS -> {
                glyph(g,11,x+12,y+29,MUTED);
                line(g,tr("owner","Owner • %s",view.owner()),34,33,150,TEXT);
                if (view.manager()) {
                    pageLabel(g,memberPage,view.members().size());
                    if (view.members().isEmpty()) centered(g,tr("no_members","No players invited.").getString(),W/2,103,W-24,MUTED);
                } else {
                    centered(g,view.canCharge() ? tr("member","Member").getString() : tr("guest","Guest").getString(),
                            W/2,83,W-24,TEXT);
                    centered(g,view.canCharge() ? tr("allowed","Wireless charging available").getString()
                            : tr("ask","Ask the owner for an invite.").getString(),W/2,102,W-24,MUTED);
                }
            }
            case SETTINGS, CREATE -> {
                if (section == SETTINGS && !view.manager()) {
                    glyph(g,11,x+12,y+51,MUTED);
                    line(g,tr("owner","Owner • %s",view.owner()),34,55,150,TEXT);
                    glyph(g,view.open()?9:8,x+12,y+72,MUTED);
                    line(g,view.open() ? tr("public","Public") : tr("private","Private"),34,76,150,accent);
                    centered(g,tr("locked","Only managers can edit.").getString(),W/2,111,W-24,MUTED);
                } else {
                    line(g,tr("network_name","Network name"),12,34,W-24,MUTED);
                    line(g,tr("color","Network color"),12,72,103,MUTED);
                    right(g,String.format(Locale.ROOT,"#%06X",(section == CREATE ? createColor : view.color()) & 0xffffff),
                            x+W-12,y+72,62,accent);
                    box(g,12,116,W-24,1,LINE);
                    glyph(g,section==SETTINGS && view.open()?9:8,x+12,y+130,MUTED);
                    if (section == CREATE) line(g,tr("private_new","Starts private."),34,134,150,MUTED);
                    else {
                        line(g,tr("visibility","Who can join"),34,134,76,TEXT);
                        if (!view.admin()) right(g,(view.open() ? tr("public","Public") : tr("private","Private")).getString(),
                                x+W-12,y+134,72,accent);
                        centered(g,view.open() ? tr("public_note","Anyone can draw power.").getString()
                                : tr("private_note","Only invited players can join.").getString(),W/2,166,W-24,MUTED);
                    }
                }
            }
            case MEMBER -> {
                glyph(g,view.managers().contains(member) ? 11 : 10,x+W/2-8,y+33,MUTED);
                centered(g,member,W/2,52,W-24,TEXT);
                centered(g,role(member),W/2,64,W-24,accent);
                if (confirmTransfer) {
                    centered(g,tr("confirm_title","Transfer ownership?").getString(),W/2,95,W-24,AMBER);
                    centered(g,tr("lose","You’ll become a member.").getString(),W/2,112,W-24,TEXT);
                }
            }
        }
        super.extractRenderState(g,mx,my,dt);
        if (System.nanoTime() < noticeUntil) {
            int span = footer(g,notice,AMBER);
            hover(g,mx,my,(W-span)/2,H+2,span,15,notice);
        }
    }

    private int footer(GuiGraphicsExtractor g, String message, int color) {
        int span = Math.min(width-10,Math.max(W,font.width(message)+12));
        g.fill((width-span)/2,y+H+2,(width+span)/2,y+H+17,WELL);
        centered(g,message,W/2,H+6,span-8,color);
        return span;
    }

    private void drawDashboard(GuiGraphicsExtractor g, int mx, int my) {
        if (view.network().isEmpty()) {
            glyph(g,1,x+W/2-8,y+62,MUTED);
            centered(g,tr("unlinked","Disconnected").getString(),W/2,93,W-24,MUTED);
            centered(g,view.controller() ? tr("start_network","Join a network or create one.").getString()
                    : tr("join_network","Open Networks to join.").getString(),W/2,166,W-24,TEXT);
            return;
        }
        long stored = view.stored(), capacity = view.bufferCapacity();
        double fill = capacity > 0 ? Math.clamp((double)stored / capacity, 0.0, 1.0) : 0;
        String percentage = fill == 0 ? "0%" : fill < 0.001 ? "<0.1%"
                : fill > 0.999 && fill < 1 ? ">99.9%" : String.format(Locale.ROOT,"%.1f%%",fill * 100);
        line(g,tr("network_balance","Network energy"),12,34,120,MUTED);
        right(g,capacity == 0 ? "–" : percentage,x+W-12,y+34,48,accent());
        draw(g,amount(stored)+" FE",x+12,y+48,82,TEXT);
        right(g,tr("buffer_capacity","Buffer %s FE",amount(capacity)).getString(),x+W-12,y+48,87,MUTED);
        frame(g,x+12,y+62,W-24,12,WELL,LINE);
        int filled = (int)Math.round((W-28)*fill);
        if (filled > 0) box(g,14,64,filled,8,accent());
        hover(g,mx,my,12,32,W-24,43,String.format(Locale.ROOT,"%,d FE\n%s: %,d FE",stored,
                tr("buffer_limit","Buffer capacity").getString(),capacity));

        flowReading(g,mx,my,12,tr("collected","Collected"),view.input(),AMBER);
        flowReading(g,mx,my,100,tr("supplied","Supplied"),view.output(),CYAN);
        box(g,12,112,W-24,1,LINE);
        line(g,tr("storage_blocks","Storage blocks"),12,121,125,MUTED);
        right(g,Integer.toString(view.storageBlocks()),x+W-12,y+121,44,TEXT);
        line(g,tr("controllers","Controllers"),12,138,125,MUTED);
        right(g,Integer.toString(view.controllers()),x+W-12,y+138,44,TEXT);
        if (view.storage()) centered(g,tr("storage_size","1,000,000,000 FE per block").getString(),W/2,166,W-24,MUTED);
    }

    private void flowReading(GuiGraphicsExtractor g, int mx, int my, int left, Component title, long value, int ink) {
        line(g,title,left,82,84,MUTED);
        draw(g,amount(value)+" FE/t",x+left,y+95,84,ink);
        hover(g,mx,my,left,80,84,26,String.format(Locale.ROOT,"%,d FE/t",value));
    }

    private void drawNode(GuiGraphicsExtractor g, int mx, int my) {
        var row = view.selected();
        int color = row.collector() ? AMBER : CYAN;
        long rate = row.collector() ? row.input() : row.output();
        g.item(row.collector() ? collectorIcon : supplierIcon,x+12,y+92);
        String transfer = transferText(rate,row.collector());
        String type = (row.collector() ? tr("collector","Collector") : tr("supplier","Supplier")).getString();
        // An idle explanation takes priority over a redundant zero rate.
        boolean showRate = rate != 0 || font.width(row.status()) + font.width(transfer) <= W-51;
        draw(g,rate == 0 ? row.status() : type,x+33,y+90,showRate ? W-51-font.width(transfer) : W-45,TEXT);
        if (showRate) right(g,transfer,x+W-12,y+90,76,rate>0 ? color : MUTED);
        line(g,tr("stored","Stored"),33,102,65,MUTED);
        right(g,amount(view.stored())+" FE",x+W-12,y+102,78,TEXT);
        hover(g,mx,my,12,88,20,24,(type.equals(row.label()) ? type : type+" • "+row.label())
                +"\n"+row.location()+"\n"+row.status());
        hover(g,mx,my,W-90,88,78,24,String.format(Locale.ROOT,"%,d FE/t\n%s: %,d FE",
                rate,tr("stored","Stored").getString(),view.stored()));
        hover(g,mx,my,12,29,70,15,label.value()+"\n"+row.location());
        hover(g,mx,my,12,48,70,15,tr("priority_help","Higher priorities go first. Choose -100 to 100.").getString());
        hover(g,mx,my,12,67,70,15,tr("limit_help","Use 0 for no limit, or enter up to 2,147,483,647 FE/t.").getString());
        line(g,tr("unlimited","Bypass limit"),12,121,112,MUTED);
        line(g,tr("signal","Redstone"),12,140,68,MUTED);
    }

    private void pageLabel(GuiGraphicsExtractor g, int page, int count) {
        if (count > 4) centered(g,(page+1)+" / "+(lastPage(count,4)+1),W/2,166,138,MUTED);
    }

    private void drawFlow(GuiGraphicsExtractor g, int mx, int my) {
        long[] values = {view.input(),view.output(),view.stored()};
        Component[] names = {tr("collected","Collected"),tr("supplied","Supplied"),tr("stored","Stored")};
        int[] inks = {AMBER,CYAN,TEXT};
        for (int i=0; i<3; i++) {
            int left = 12+58*i;
            String unit = i == 2 ? " FE" : " FE/t";
            line(g,names[i],left,34,56,MUTED);
            draw(g,amount(values[i])+unit,x+left,y+47,56,inks[i]);
            hover(g,mx,my,left,31,56,26,String.format(Locale.ROOT,"%,d%s",values[i],unit));
        }
        box(g,12,64,W-24,85,WELL);
        for (int i=0; i<5; i++) box(g,16,70+i*18,W-32,1,0xff22262b);
        long peak = 0;
        for (int i=0; i<samples; i++) peak = Math.max(peak,Math.max(received[i],delivered[i]));
        double scale = 35d/Math.max(1,peak);
        int start = 16+(received.length-samples)*4;
        for (int i=0; i<samples; i++) {
            int left = start+i*4;
            int up = (int)Math.ceil(received[i]*scale);
            int down = (int)Math.ceil(delivered[i]*scale);
            if (up > 0) {
                box(g,left,106-up,4,up,0xff3d3021);
                box(g,left,106-up,4,1,AMBER);
            }
            if (down > 0) {
                box(g,left,107,4,down,0xff1e323e);
                box(g,left,106+down,4,1,CYAN);
            }
        }
        box(g,16,106,W-32,1,LINE);
        if (peak == 0) centered(g,tr("idle","Waiting for power flow").getString(),W/2,86,W-32,MUTED);
        int index = Math.floorDiv(mx-x-start,4);
        if (index >= 0 && index < samples && my >= y+64 && my < y+149) {
            box(g,start+4*index,70,1,73,MUTED);
            hover(g,mx,my,12,64,W-24,85,String.format(Locale.ROOT,"%s%,d / %s%,d FE/t",
                    sign(received[index],true),received[index],sign(delivered[index],false),delivered[index]));
        }
        line(g,tr("scale","Peak %s FE/t",amount(peak)),12,166,93,TEXT);
    }
}
