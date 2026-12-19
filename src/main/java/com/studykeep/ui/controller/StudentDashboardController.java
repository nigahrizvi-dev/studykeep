package com.studykeep.ui.controller;

import com.studykeep.StudyKeepApp;
import com.studykeep.config.AppConfig;
import com.studykeep.dao.local.FileNoteCacheDao;
import com.studykeep.dao.supabase.SupabaseProfileDao;
import com.studykeep.dao.supabase.SupabaseSyncDao;
import com.studykeep.exception.AppException;
import com.studykeep.exception.NetworkException;
import com.studykeep.exception.SessionExpiredException;
import com.studykeep.model.*;
import com.studykeep.security.Session;
import com.studykeep.service.NoteService;
import com.studykeep.service.ProfileService;
import com.studykeep.service.SyncService;
import com.studykeep.ui.*;
import com.studykeep.util.Alerts;
import com.studykeep.util.AppLog;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.MouseButton;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.*;
import javafx.util.Duration;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

/** The notes screen (Google-Keep style): sidebar, composer, note cards, reminder banner. */
public class StudentDashboardController extends DashboardController {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("EEE d MMM, h:mm a", Locale.ENGLISH);
    private static final String BODY_PROMPT = "Take a note…   e.g. “Submit lab report by Friday 5pm”";
    private static final String LIST_PROMPT = "One item per line…   e.g. “Quiz 1: 18/20”";

    @FXML private TextField searchField;
    @FXML private HBox themePicker;
    @FXML private HBox banner;
    @FXML private Label bannerText;
    @FXML private VBox sidebar;
    @FXML private Label heading;
    @FXML private VBox composer;
    @FXML private TextField titleField;
    @FXML private TextArea bodyField;
    @FXML private CheckBox checklistBox;
    @FXML private FlowPane grid;

    private NoteService notes;
    private SyncService sync;
    private final ProfileService profileService = new ProfileService();
    private final List<Timeline> timers = new ArrayList<>();
    private final Map<Theme, Button> swatches = new EnumMap<>(Theme.class);
    private Theme lastLight = Theme.LAVENDER, lastDark = Theme.MIDNIGHT;

    private String view = "ALL";                                  // "ALL", "URGENT" or a category id
    private Map<String, String> categoryNames = new HashMap<>();
    private final Map<String, String> drafts = new HashMap<>();   // unsent "add item" text, per note
    private boolean left;

    // =====================================================================
    // Opening and closing
    // =====================================================================
    @Override
    protected void onOpen() {
        User me = Session.currentUser();
        notes = new NoteService(new FileNoteCacheDao(
                AppConfig.get().dataDir().resolve("users").resolve(me.getId() + ".json")));
        notes.addListener(() -> Platform.runLater(this::refreshAll));

        buildThemePicker();
        applyTheme(Theme.parse(notes.theme()));
        searchField.textProperty().addListener((o, a, b) -> refreshNotes());
        checklistBox.selectedProperty().addListener((o, a, on) -> bodyField.setPromptText(on ? LIST_PROMPT : BODY_PROMPT));

        sync = new SyncService(notes, new SupabaseSyncDao(), new SupabaseProfileDao(),
                (online, msg) -> Platform.runLater(() -> { if (!left) setStatus(online, msg); }),
                () -> Platform.runLater(() -> {
                    if (!left) ErrorHandler.handle(new SessionExpiredException("Your sign-in has expired. Please sign in again."));
                }));
        notes.setSyncTrigger(sync::requestSync);
        sync.start();

        every(30, this::refreshAll);          // "due in", overdue and the Urgent list move with the clock
        every(60, this::checkReminders);      // Windows notifications
        checkReminders();                     // catch-up after a restart
        refreshAll();
        loadProfile();
    }

    @Override
    public void onLeave() {
        if (left) return;
        left = true;
        timers.forEach(Timeline::stop);
        if (sync != null) sync.stop();
    }

    @Override
    protected boolean confirmLogout() {
        int waiting = notes.unsyncedCount();
        return waiting == 0 || Alerts.confirm("Log out",
                waiting + " change(s) have not been uploaded yet. They will upload the next time you sign in to this "
                        + "account on this computer. Log out anyway?");
    }

    /** Refreshes the name and the saved theme from Supabase. Offline: keeps what is on this computer. */
    private void loadProfile() {
        UiTask.quiet(() -> {
                    User me = profileService.refreshMe();
                    return new Object[] { me, profileService.myTheme() };
                },
                r -> {
                    if (left) return;
                    showUser((User) r[0]);
                    if (notes.adoptServerTheme((String) r[1])) applyTheme(Theme.parse((String) r[1]));
                },
                err -> {
                    if (left) return;
                    Throwable e = ErrorHandler.unwrap(err);
                    if (e instanceof NetworkException) return;                  // offline is fine
                    if (e instanceof SessionExpiredException) { ErrorHandler.handle(e); return; }
                    if (e instanceof AppException app && app.getMessage().contains("blocked")) {
                        onLeave();
                        Session.clear();
                        SceneRouter.goTo("Login.fxml");
                        Alerts.error(app.getTitle(), app.getMessage());
                        return;
                    }
                    AppLog.warn("Profile could not be loaded: " + e.getMessage());
                });
    }

    private void every(int seconds, Runnable r) {
        Timeline t = new Timeline(new KeyFrame(Duration.seconds(seconds), e -> r.run()));
        t.setCycleCount(Timeline.INDEFINITE);
        t.play();
        timers.add(t);
    }

    /** Runs a note change; a rule that says no (e.g. a too-long title) is shown as a pop-up. */
    private void act(Runnable change) {
        try {
            change.run();
        } catch (RuntimeException e) {
            ErrorHandler.handle(e);
        }
    }

    // =====================================================================
    // Theme
    // =====================================================================
    /** A row of colour circles: pastel (light) themes on the left, dark themes on the right. */
    private void buildThemePicker() {
        themePicker.getChildren().clear();
        for (Theme t : Theme.values()) {
            if (t == Theme.GRAPHITE) {                       // divider between light and dark
                Separator sep = new Separator(Orientation.VERTICAL);
                HBox.setMargin(sep, new Insets(0, 4, 0, 4));
                themePicker.getChildren().add(sep);
            }
            Button b = new Button();
            b.getStyleClass().add("swatch");
            b.setMinSize(24, 24);
            b.setPrefSize(24, 24);
            b.setMaxSize(24, 24);
            b.setStyle("-fx-background-color: linear-gradient(to bottom right, "
                    + t.getSwatchBg() + " 0%, " + t.getSwatchBg() + " 50%, "
                    + t.getSwatchAccent() + " 50%, " + t.getSwatchAccent() + " 100%);");
            b.setTooltip(new Tooltip(t.getLabel()));
            b.setOnAction(e -> chooseTheme(t));
            swatches.put(t, b);
            themePicker.getChildren().add(b);
        }
    }

    @FXML
    private void handleModeToggle() {
        chooseTheme(SceneRouter.theme().isDark() ? lastLight : lastDark);
    }

    private void chooseTheme(Theme t) {
        applyTheme(t);
        notes.setTheme(t.name());              // saved here at once, and in the profile at the next sync
    }

    private void applyTheme(Theme t) {
        swatches.forEach((th, b) -> {
            b.getStyleClass().remove("current");
            if (th == t) b.getStyleClass().add("current");
        });
        if (t.isDark()) lastDark = t; else lastLight = t;
        SceneRouter.applyTheme(t);
    }

    // =====================================================================
    // Refreshing
    // =====================================================================
    private void refreshAll() {
        if (left) return;
        refreshSidebar();
        refreshNotes();
        refreshBanner();
    }

    private void refreshSidebar() {
        List<Note> all = notes.notes();
        long now = System.currentTimeMillis();
        long urgent = all.stream().filter(n -> NoteService.isUrgent(n, now)).count();
        List<Category> cats = notes.categories();
        categoryNames = cats.stream().collect(Collectors.toMap(Category::getId, Category::getName));
        if (!view.equals("ALL") && !view.equals("URGENT") && !categoryNames.containsKey(view)) view = "ALL";

        sidebar.getChildren().clear();
        sidebar.getChildren().add(sideButton("📝  All notes  (" + all.size() + ")", "ALL", true, null));
        sidebar.getChildren().add(sideButton("🔥  Urgent  (" + urgent + ")", "URGENT", false, null));

        Label catLabel = new Label("CATEGORIES  ·  drop notes here");
        catLabel.getStyleClass().add("muted");
        VBox.setMargin(catLabel, new Insets(14, 0, 4, 8));
        sidebar.getChildren().add(catLabel);

        for (Category c : cats) {
            long count = all.stream().filter(n -> c.getId().equals(n.getCategoryId())).count();
            Button b = sideButton("📁  " + c.getName() + "  (" + count + ")", c.getId(), true, c.getId());
            MenuItem del = new MenuItem("Delete category");
            del.setOnAction(e -> {
                if (Alerts.confirm("Delete category",
                        "Delete “" + c.getName() + "”? Its notes are kept and become uncategorised.")) {
                    if (c.getId().equals(view)) view = "ALL";
                    act(() -> notes.deleteCategory(c.getId()));
                }
            });
            b.setContextMenu(new ContextMenu(del));
            sidebar.getChildren().add(b);
        }

        Button addCat = new Button("＋  New category");
        addCat.getStyleClass().add("side-item");
        addCat.setMaxWidth(Double.MAX_VALUE);
        addCat.setOnAction(e -> Alerts.askText("New category", "Category name (e.g. “Physics”)", "")
                .ifPresent(name -> act(() -> notes.addCategory(name))));
        sidebar.getChildren().add(addCat);
    }

    /** A sidebar entry. If dropTarget is true, notes can be dragged onto it (categoryId null = uncategorised). */
    private Button sideButton(String text, String viewKey, boolean dropTarget, String categoryId) {
        Button b = new Button(text);
        b.setMaxWidth(Double.MAX_VALUE);
        b.getStyleClass().add("side-item");
        if (view.equals(viewKey)) b.getStyleClass().add("selected");
        b.setOnAction(e -> { view = viewKey; refreshAll(); });

        if (dropTarget) {
            b.setOnDragOver(e -> {
                if (e.getDragboard().hasString()) e.acceptTransferModes(TransferMode.MOVE);
                e.consume();
            });
            b.setOnDragEntered(e -> { if (e.getDragboard().hasString()) b.getStyleClass().add("drop-hover"); });
            b.setOnDragExited(e -> b.getStyleClass().remove("drop-hover"));
            b.setOnDragDropped(e -> {
                Dragboard db = e.getDragboard();
                boolean ok = db.hasString();
                if (ok) act(() -> notes.moveNote(db.getString(), categoryId));
                e.setDropCompleted(ok);
                e.consume();
            });
        }
        return b;
    }

    private void refreshNotes() {
        if (left) return;
        grid.getChildren().clear();
        long now = System.currentTimeMillis();
        String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase();

        List<Note> list = notes.notes().stream()           // pinned notes are already first
                .filter(n -> switch (view) {
                    case "ALL" -> true;
                    case "URGENT" -> NoteService.isUrgent(n, now);
                    default -> view.equals(n.getCategoryId());
                })
                .filter(n -> q.isEmpty() || n.getTitle().toLowerCase().contains(q) || n.allText().toLowerCase().contains(q))
                .collect(Collectors.toList());
        if (view.equals("URGENT")) list.sort(Comparator.comparingLong(a -> NoteService.nextReminder(a, now)));

        heading.setText(switch (view) {
            case "ALL" -> "All notes";
            case "URGENT" -> "Urgent – overdue or due within 3 days";
            default -> categoryNames.getOrDefault(view, "All notes");
        });
        boolean urgentView = view.equals("URGENT");
        composer.setVisible(!urgentView);
        composer.setManaged(!urgentView);

        if (list.isEmpty()) {
            Label empty = new Label(urgentView ? "Nothing urgent. Accepted reminders show up here as they get close."
                    : "No notes here yet.");
            empty.getStyleClass().add("muted");
            grid.getChildren().add(empty);
        }
        for (Note n : list) grid.getChildren().add(card(n, now));
    }

    private void refreshBanner() {
        List<Note> urgent = notes.urgentNotes();
        if (urgent.isEmpty()) {
            banner.setVisible(false);
            banner.setManaged(false);
            return;
        }
        long now = System.currentTimeMillis();
        long overdue = urgent.stream().filter(n -> NoteService.isOverdue(n, now)).count();
        Note first = urgent.get(0);
        long next = NoteService.nextReminder(first, now);
        String what = !first.getTitle().isBlank() ? first.getTitle() : firstLine(first.allText());
        bannerText.setText("⏰  " + urgent.size() + " urgent reminder" + (urgent.size() == 1 ? "" : "s")
                + ".  Next: “" + what + "” " + (next < now ? "was due " : "at ") + fmt(next)
                + (overdue > 0 ? "   ·   " + overdue + " overdue" : ""));
        banner.getStyleClass().remove("overdue");
        if (overdue > 0) banner.getStyleClass().add("overdue");
        banner.setVisible(true);
        banner.setManaged(true);
    }

    @FXML
    private void handleViewUrgent() {
        view = "URGENT";
        refreshAll();
    }

    // =====================================================================
    // Note card
    // =====================================================================
    private Node card(Note n, long now) {
        VBox card = new VBox(8);
        card.getStyleClass().add("note-card");
        card.setPrefWidth(240);
        card.setMaxWidth(240);

        VBox content = new VBox(4);
        if (n.isPinned() || !n.getTitle().isBlank()) {
            HBox head = new HBox(6);
            head.setAlignment(Pos.CENTER_LEFT);
            if (n.isPinned()) {
                Label pin = new Label("📌");
                pin.setTooltip(new Tooltip("Pinned"));
                head.getChildren().add(pin);
            }
            if (!n.getTitle().isBlank()) {
                Label t = new Label(n.getTitle());
                t.getStyleClass().add("note-title");
                t.setWrapText(true);
                head.getChildren().add(t);
            }
            content.getChildren().add(head);
        }
        if (n.isChecklist()) {
            content.getChildren().add(checklistNode(n));
        } else {
            Label body = new Label(n.getText());
            body.setWrapText(true);
            body.setMaxHeight(130);
            content.getChildren().add(body);
            content.setOnMouseClicked(e -> { if (e.getButton() == MouseButton.PRIMARY) editNote(n.getId()); });
        }
        card.getChildren().add(content);

        switch (n.getReminderState()) {
            case SUGGESTED -> {
                VBox box = new VBox(6);
                Label when = new Label(scheduleLine(n));
                when.setWrapText(true);
                when.getStyleClass().add("suggest");
                box.getChildren().add(when);

                if (n.isReminderClamped() && n.getDeadlineAt() > 0) {
                    Label clamp = new Label("The reminder time has passed, so it is set to now. Due in "
                            + untilText(n.getDeadlineAt(), now) + ".");
                    clamp.setWrapText(true);
                    clamp.getStyleClass().add("muted");
                    box.getChildren().add(clamp);
                }

                if (n.getDeadlineAt() > 0) {
                    ComboBox<ReminderChoice> choice = new ComboBox<>(FXCollections.observableArrayList(ReminderChoice.values()));
                    choice.setConverter(new EnumConverter<>(ReminderChoice.class, ReminderChoice::getLabel));
                    choice.setValue(n.getReminderChoice());     // set before the handler, so this does not fire it
                    choice.setMaxWidth(Double.MAX_VALUE);
                    choice.setTooltip(new Tooltip("When to remind you"));
                    choice.setOnAction(e -> {
                        ReminderChoice picked = choice.getValue();
                        if (picked != null && picked != n.getReminderChoice()) act(() -> notes.setReminderChoice(n.getId(), picked));
                    });
                    box.getChildren().add(choice);
                }

                Button yes = new Button("Accept");
                yes.getStyleClass().add("primary-small");
                yes.setOnAction(e -> act(() -> notes.setReminderState(n.getId(), ReminderState.ACCEPTED)));
                Button no = new Button("Dismiss");
                no.setOnAction(e -> act(() -> notes.setReminderState(n.getId(), ReminderState.DISMISSED)));
                box.getChildren().add(new HBox(6, yes, no));
                card.getChildren().add(box);
            }
            case ACCEPTED -> {
                boolean late = NoteService.isOverdue(n, now);
                long shown = n.getDeadlineAt() > 0 ? n.getDeadlineAt() : n.getReminderAt();
                Label l = new Label((late ? "⚠ Overdue: " : "⏰ Due ") + fmt(shown));
                l.getStyleClass().addAll("due-chip", late ? "late" : "on-time");
                l.setMaxWidth(Region.USE_PREF_SIZE);   // keep the chip as wide as its text
                VBox box = new VBox(4, l);
                if (n.getDeadlineAt() > 0) {
                    Label remind = new Label("Remind " + remindTimes(n));
                    remind.setWrapText(true);
                    remind.getStyleClass().add("muted");
                    box.getChildren().add(remind);
                }
                Button done = new Button("Mark done");
                done.setOnAction(e -> act(() -> notes.setReminderState(n.getId(), ReminderState.DONE)));
                box.getChildren().add(done);
                card.getChildren().add(box);
            }
            case DONE -> {
                Label l = new Label("✔ Done");
                l.getStyleClass().add("muted");
                card.getChildren().add(l);
            }
            default -> { }
        }

        HBox footer = new HBox(6);
        footer.setAlignment(Pos.CENTER_LEFT);
        String cat = n.getCategoryId() == null ? null : categoryNames.get(n.getCategoryId());
        if (cat != null) {
            Label tag = new Label("📁 " + cat);
            tag.getStyleClass().add("tag");
            footer.getChildren().add(tag);
        }
        Region sp = new Region();
        HBox.setHgrow(sp, Priority.ALWAYS);
        Button edit = new Button("✎");
        edit.getStyleClass().add("icon-btn");
        edit.setTooltip(new Tooltip("Edit note"));
        edit.setOnAction(e -> editNote(n.getId()));
        Button pin = new Button("📌");
        pin.getStyleClass().add("icon-btn");
        pin.setTooltip(new Tooltip(n.isPinned() ? "Unpin" : "Pin to top"));
        pin.setOnAction(e -> act(() -> notes.setPinned(n.getId(), !n.isPinned())));
        Button del = new Button("🗑");
        del.getStyleClass().add("icon-btn");
        del.setTooltip(new Tooltip("Delete note"));
        del.setOnAction(e -> act(() -> notes.deleteNote(n.getId())));
        footer.getChildren().addAll(sp, edit, pin, del);
        card.getChildren().add(footer);

        // drag the card onto a category in the sidebar
        card.setOnDragDetected(e -> {
            Dragboard db = card.startDragAndDrop(TransferMode.MOVE);
            ClipboardContent cc = new ClipboardContent();
            cc.putString(n.getId());
            db.setContent(cc);
            e.consume();
        });
        return card;
    }

    /**
     * The checklist on a card. Unchecked items first, then checked ones (as in Google Keep).
     * Ticking a box saves straight away. ✕ removes an item. The field at the bottom adds one.
     */
    private Node checklistNode(Note n) {
        VBox list = new VBox(2);
        List<CheckItem> ordered = new ArrayList<>();
        n.getItems().stream().filter(it -> !it.isDone()).forEach(ordered::add);
        n.getItems().stream().filter(CheckItem::isDone).forEach(ordered::add);
        for (CheckItem it : ordered) {
            CheckBox cb = new CheckBox(it.getText());
            cb.setWrapText(true);
            cb.setSelected(it.isDone());
            cb.setOnAction(e -> act(() -> notes.setItemDone(n.getId(), it.getId(), cb.isSelected())));
            Button x = new Button("✕");
            x.getStyleClass().add("icon-btn");
            x.setTooltip(new Tooltip("Remove item"));
            x.setOnAction(e -> act(() -> notes.removeItem(n.getId(), it.getId())));
            Region sp = new Region();
            HBox.setHgrow(cb, Priority.ALWAYS);
            HBox row = new HBox(4, cb, sp, x);
            row.setAlignment(Pos.CENTER_LEFT);
            if (it.isDone()) row.setOpacity(0.55);
            list.getChildren().add(row);
        }
        TextField add = new TextField(drafts.getOrDefault(n.getId(), ""));
        add.setPromptText("Add item");
        add.textProperty().addListener((o, a, b) -> drafts.put(n.getId(), b));
        add.setOnAction(e -> {
            String t = add.getText().trim();
            if (!t.isEmpty()) {
                drafts.remove(n.getId());
                act(() -> notes.addItem(n.getId(), t));
            }
        });
        list.getChildren().add(add);
        return list;
    }

    // =====================================================================
    // Actions / dialogs
    // =====================================================================
    @FXML
    private void handleAddNote() {
        String title = titleField.getText(), text = bodyField.getText();
        if ((title == null || title.isBlank()) && (text == null || text.isBlank())) return;
        String categoryId = (view.equals("ALL") || view.equals("URGENT")) ? null : view;
        boolean asList = checklistBox.isSelected();
        try {
            notes.createNote(title, text, categoryId, asList);
            titleField.clear();
            bodyField.clear();
        } catch (RuntimeException e) {
            ErrorHandler.handle(e);                    // the text stays, so nothing typed is lost
        }
    }

    private void editNote(String id) {
        Note n = notes.get(id);
        if (n == null) return;
        Dialog<ButtonType> d = new Dialog<>();
        d.setTitle("Edit note");
        Alerts.style(d);
        TextField t = new TextField(n.getTitle());
        t.setPromptText("Title");
        TextArea a = new TextArea(n.isChecklist() ? checklistAsText(n) : n.getText());
        a.setWrapText(true);
        a.setPrefRowCount(10);
        a.setPrefWidth(440);
        if (n.isChecklist()) a.setPromptText("One item per line.  [x] = done,  [ ] = not done");
        d.getDialogPane().setContent(new VBox(8, t, a));
        ButtonType save = new ButtonType("Save", ButtonBar.ButtonData.OK_DONE);
        d.getDialogPane().getButtonTypes().addAll(save, ButtonType.CANCEL);
        d.showAndWait().filter(b -> b == save).ifPresent(b -> act(() -> {
            if (n.isChecklist()) {
                List<CheckItem> items = parseItems(a.getText(), n.getItems());
                if (t.getText().isBlank() && items.isEmpty()) notes.deleteNote(id);
                else notes.updateChecklist(id, t.getText(), items);
            } else {
                if (t.getText().isBlank() && a.getText().isBlank()) notes.deleteNote(id);
                else notes.updateNote(id, t.getText(), a.getText());
            }
        }));
    }

    private static String checklistAsText(Note n) {
        return n.getItems().stream().map(it -> (it.isDone() ? "[x] " : "[ ] ") + it.getText())
                .collect(Collectors.joining("\n"));
    }

    /** Reads "[x] text" / "[ ] text" lines back into items. Items keep their ids by position. */
    private static List<CheckItem> parseItems(String text, List<CheckItem> old) {
        List<CheckItem> out = new ArrayList<>();
        for (String raw : (text == null ? "" : text).split("\\R")) {
            String s = raw.strip();
            boolean done = false;
            if (s.regionMatches(true, 0, "[x]", 0, 3)) { done = true; s = s.substring(3).strip(); }
            else if (s.startsWith("[ ]")) { s = s.substring(3).strip(); }
            if (s.isEmpty()) continue;
            String itemId = out.size() < old.size() ? old.get(out.size()).getId() : UUID.randomUUID().toString();
            out.add(new CheckItem(itemId, s, done));
        }
        return out;
    }

    // =====================================================================
    // Notifications
    // =====================================================================
    /** Shows a Windows notification for every reminder that is due and has not been shown on this computer. */
    private void checkReminders() {
        TrayNotifier tray = StudyKeepApp.tray();
        if (left || !tray.available()) return;   // no tray: the in-app banner and Urgent view still show reminders
        List<NoteService.DueReminder> due = notes.takeDueReminders(System.currentTimeMillis());
        if (due.isEmpty()) return;
        if (due.size() == 1) {
            NoteService.DueReminder d = due.get(0);
            tray.show("⏰ " + titleOf(d.title(), d.text()),
                    "Due " + fmt(d.deadlineAt() > 0 ? d.deadlineAt() : d.at()));
        } else {
            // several at once (e.g. after the computer was off): one summary instead of a pile of pop-ups
            String names = due.stream().limit(3).map(d -> titleOf(d.title(), d.text()))
                    .collect(Collectors.joining(", "));
            tray.show("⏰ " + due.size() + " reminders", names + (due.size() > 3 ? " and more" : ""));
        }
    }

    // =====================================================================
    // Helpers
    // =====================================================================
    private static String titleOf(String title, String text) {
        String t = !title.isBlank() ? title : firstLine(text);
        return t.length() > 60 ? t.substring(0, 60) + "…" : t;
    }

    /** "Due Fri 18 Dec, 5:00 PM · Remind Thu 17 Dec, 9:00 AM", or the single-time text for notes without a deadline. */
    private static String scheduleLine(Note n) {
        if (n.getDeadlineAt() <= 0) return "⏰ Remind me " + fmt(n.getReminderAt()) + "?";
        return "Due " + fmt(n.getDeadlineAt()) + "  ·  Remind " + remindTimes(n) + "?";
    }

    /** The reminder time, and the second one too if there is one. */
    private static String remindTimes(Note n) {
        return fmt(n.getReminderAt()) + (n.getSecondReminderAt() > 0 ? "  and  " + fmt(n.getSecondReminderAt()) : "");
    }

    /** A short "50 min", "3 h" or "2 days" for a time in the future. */
    private static String untilText(long millis, long now) {
        long mins = Math.max(0, (millis - now) / 60_000);
        if (mins < 60) return mins + " min";
        if (mins < 48 * 60) return (mins / 60) + " h";
        return (mins / (24 * 60)) + " days";
    }

    private static String fmt(long millis) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneId.systemDefault()).format(WHEN);
    }

    private static String firstLine(String s) {
        String line = s.strip().split("\\R", 2)[0];
        return line.length() > 50 ? line.substring(0, 50) + "…" : line;
    }
}
