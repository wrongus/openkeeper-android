package toniarts.openkeeper.game.state;

import de.lessvoid.nifty.controls.Label;
import de.lessvoid.nifty.controls.ListBox;
import de.lessvoid.nifty.controls.TextField;
import de.lessvoid.nifty.elements.Element;
import de.lessvoid.nifty.elements.render.TextRenderer;
import de.lessvoid.nifty.tools.SizeValue;
import java.io.File;
import java.util.List;
import toniarts.openkeeper.Main;
import toniarts.openkeeper.game.state.PlayerScreenController.PauseMenuState;
import toniarts.openkeeper.gui.nifty.table.TableRow;

/** What the buttons of the game menu's load and save pages do */
final class SavedGamesPage {

    private final Main app;
    private final PlayerScreenController menu;
    private ListBox<TableRow> list;
    private List<SavedGames.Info> saves = List.of();
    private TextField name;
    private Label message;
    /** Shown once the page has its size, a text without room to wrap never ends */
    private String hint;
    private SavedGames.Info selected;
    /** What the confirmation is about */
    private SavedGames.Info pending;
    private String pendingName;

    SavedGamesPage(Main app, PlayerScreenController menu) {
        this.app = app;
        this.menu = menu;
    }

    /** @param name null on the page for loading */
    @SuppressWarnings("unchecked")
    void show(Element list, Element name, Element message) {
        this.list = list.getNiftyControl(ListBox.class);
        this.name = name == null ? null : name.getNiftyControl(TextField.class);
        this.message = message.getNiftyControl(Label.class);
        selected = null;
        saves = SavedGames.list();
        for (int i = 0; i < saves.size(); i++) {
            this.list.addItem(new TableRow(i, saves.get(i).title(), SavedGames.date(saves.get(i))));
        }
        if (this.name == null) {
            hint = saves.isEmpty() ? "There are no saved games yet." : null;
        } else if (!SavedGames.canSave(app)) {
            hint = whyNot();
        } else {
            this.name.setText(SavedGames.suggestName(app));
            hint = null;
        }
    }

    void hide() {
        list = null;
        name = null;
        message = null;
    }

    /** Follows the selection */
    void update() {
        if (list == null) {
            return;
        }
        if (hint != null) {
            say(hint);
        }
        List<TableRow> rows = list.getSelection();
        SavedGames.Info now = rows.isEmpty() ? null : saves.get(rows.get(0).getIndex());
        if (now != selected) {
            selected = now;
            if (now != null) {
                say("Played for " + SavedGames.played(now));
                if (name != null) {
                    name.setText(now.title());
                }
            }
        }
    }

    private String whyNot() {
        return SavedGames.isPossessing(app) ? "Leave the creature first, then you can save."
                : "Only a level that you play alone can be saved.";
    }

    private void say(String text) {
        hint = null;
        if (message != null && message.getElement().getWidth() > 100) {
            message.setText(text);
            message.setHeight(new SizeValue(message.getElement().getRenderer(TextRenderer.class).getTextHeight() + "px"));
            message.getElement().getParent().layoutElements();
        }
    }

    private void go(PauseMenuState page) {
        menu.pauseMenuNavigate(page.name(), null, null, null);
    }

    private void confirm(PauseMenuState from, String question, String action) {
        menu.pauseMenuNavigate(PauseMenuState.CONFIRMATION.name(), from.name(), question, action);
    }

    void save() {
        if (name == null || SavedGames.isBusy()) {
            return;
        }
        if (!SavedGames.canSave(app)) {
            say(whyNot());
            return;
        }
        pendingName = SavedGames.cleanName(name.getRealText());
        if (pendingName.isEmpty()) {
            say("Please enter a name first.");
            return;
        }
        pending = SavedGames.list().stream().filter(info -> info.title().equals(pendingName)).findFirst().orElse(null);
        if (pending == null) {
            saveNow();
        } else {
            confirm(PauseMenuState.SAVE, "Replace " + pendingName, "saveGameConfirmed()");
        }
    }

    void saveNow() {
        if (SavedGames.isBusy() || !SavedGames.canSave(app)) {
            return;
        }
        String title = pendingName;
        File replace = pending == null ? null : pending.file();
        go(PauseMenuState.SAVE);
        say("Saving...");
        SavedGames.save(app, title, replace, problem -> app.enqueue(() -> {
            if (app.getStateManager().getState(PlayerState.class) != null) {
                go(PauseMenuState.SAVE);
                say(problem == null ? "Saved: " + title : "Sorry, the game could not be saved.");
            }
        }));
    }

    void load() {
        if (list == null || SavedGames.isBusy()) {
            return;
        }
        if (selected == null) {
            say("Please select a saved game first.");
            return;
        }
        pending = selected;
        confirm(PauseMenuState.LOAD, "Load " + pending.title(), "loadGameConfirmed()");
    }

    void loadNow() {
        go(PauseMenuState.LOAD);
        say("Loading...");
        SavedGames.load(app, pending.file(), problem -> {
            if (problem != null) {
                app.enqueue(() -> say("Sorry, this saved game does not work."));
            }
        });
    }

    void delete() {
        if (list == null || SavedGames.isBusy()) {
            return;
        }
        if (selected == null) {
            say("Please select a saved game first.");
            return;
        }
        pending = selected;
        confirm(PauseMenuState.LOAD, "Delete " + pending.title(), "deleteGameConfirmed()");
    }

    void deleteNow() {
        SavedGames.delete(pending);
        go(PauseMenuState.LOAD);
    }
}
