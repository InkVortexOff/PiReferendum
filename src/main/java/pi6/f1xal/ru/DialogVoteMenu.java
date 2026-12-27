package pi6.f1xal.ru;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.event.ClickCallback;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

 
                                                         
                                                            
                                                                  
 
public final class DialogVoteMenu {

    private static final String CANDIDATE_INPUT = "candidate";

    private final PiReferendum plugin;

    public DialogVoteMenu(PiReferendum plugin) {
        this.plugin = plugin;
    }

    public void openVoteMenu(Player player) {
        List<String> candidates = new ArrayList<>(plugin.votes().keySet());

        if (candidates.isEmpty()) {
            return;
        }

        String currentVote = plugin.currentVote(player);

        List<SingleOptionDialogInput.OptionEntry> entries = new ArrayList<>();

        for (int i = 0; i < candidates.size(); i++) {
            String candidate = candidates.get(i);

            
            boolean initiallySelected = currentVote != null
                    ? currentVote.equals(candidate)
                    : i == 0;

            entries.add(
                    SingleOptionDialogInput.OptionEntry.create(
                            candidate,
                            plugin.component(
                                    plugin.getConfig().getString("dialog.candidate-name", "&a%candidate%"),
                                    "%candidate%", candidate
                            ),
                            initiallySelected
                    )
            );
        }

        DialogInput input = DialogInput.singleOption(
                        CANDIDATE_INPUT,
                        plugin.configComponent("dialog.candidate-label", "&eВыберите кандидата:"),
                        entries
                )
                .width(plugin.getConfig().getInt("dialog.input-width", 280))
                .labelVisible(true)
                .build();

        int total = plugin.votes().values().stream().mapToInt(Integer::intValue).sum();

        List<DialogBody> body = new ArrayList<>();

        for (String line : bodyLines(defaultBodyLines())) {
            body.add(
                    DialogBody.plainMessage(
                            plugin.component(
                                    line,
                                    "%time%", plugin.timeLeft(),
                                    "%total%", String.valueOf(total),
                                    "%count%", String.valueOf(candidates.size())
                            )
                    )
            );
        }

        if (currentVote != null) {
            body.add(
                    DialogBody.plainMessage(
                            plugin.component(
                                    plugin.getConfig().getString("dialog.current-vote-line", "&7Ваш текущий голос: &f%currentvote%"),
                                    "%currentvote%", currentVote
                            )
                    )
            );
        }

        Dialog dialog = Dialog.create(builder -> builder.empty()
                .base(DialogBase.builder(plugin.dialogTitle())
                        .canCloseWithEscape(plugin.getConfig().getBoolean("dialog.can-close-with-escape", true))
                        .body(body)
                        .inputs(List.of(input))
                        .build())
                .type(DialogType.confirmation(
                        ActionButton.builder(plugin.configComponent("dialog.confirm-name", "&aГолосовать"))
                                .tooltip(plugin.configComponent("dialog.confirm-tooltip", "&7Подтвердить голос за выбранного кандидата"))
                                .width(100)
                                .action(DialogAction.customClick(this::onConfirm, callbackOptions()))
                                .build(),
                        ActionButton.builder(plugin.configComponent("dialog.cancel-name", "&cОтмена"))
                                .tooltip(plugin.configComponent("dialog.cancel-tooltip", "&7Закрыть без голоса"))
                                .width(100)
                                .action(null)
                                .build()
                ))
        );

        plugin.playSound(player, "sounds.open-menu", "BLOCK_NOTE_BLOCK_PLING");
        player.showDialog(dialog);
    }

    private void onConfirm(DialogResponseView view, Audience audience) {
        if (!(audience instanceof Player player)) {
            return;
        }

        String candidate = view.getText(CANDIDATE_INPUT);

        if (candidate == null || candidate.isEmpty()) {
            plugin.sendError(player, "messages.invalid-candidate", "&cВыберите кандидата.");
            return;
        }

        plugin.registerVote(player, candidate);
    }

    private ClickCallback.Options callbackOptions() {
        return ClickCallback.Options.builder()
                .uses(1)
                .lifetime(ClickCallback.DEFAULT_LIFETIME)
                .build();
    }

    private List<String> defaultBodyLines() {
        return List.of(
                "&7Выберите кандидата и нажмите &aГолосовать&7.",
                "&7Кандидатов: &f%count%",
                "&7До конца: &f%time%",
                "&7Всего голосов: &f%total%"
        );
    }

    private List<String> bodyLines(List<String> defaults) {
        List<String> lines = plugin.getConfig().getStringList("dialog.body");

        if (lines.isEmpty()) {
            return defaults;
        }

        return lines;
    }
}