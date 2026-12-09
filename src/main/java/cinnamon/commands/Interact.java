package cinnamon.commands;

import cinnamon.text.Text;
import cinnamon.world.entity.Entity;
import cinnamon.world.entity.living.LivingEntity;

import java.util.Stack;

import static cinnamon.commands.CommandParser.ERROR_STYLE;

public class Interact implements Command {

    @Override
    public Text execute(CommandSource source, Stack<String> args) {
        if (args.isEmpty())
            return Text.of("Failed to execute command, missing arguments").withStyle(ERROR_STYLE);

        //parse target entity
        Entity entity = CommandParser.parseEntity(source, args.pop());
        if (entity == null)
            return Text.of("Target not found").withStyle(ERROR_STYLE);
        if (!(entity instanceof LivingEntity target))
            return Text.of("Target is unable to interact").withStyle(ERROR_STYLE);

        //run the interaction
        if (args.isEmpty())
            return Text.of("Failed to execute command, missing arguments").withStyle(ERROR_STYLE);

        String arg = args.pop();
        switch (arg.toLowerCase()) {
            case "use" -> {
                target.useAction();
                return Text.of(target.getNameRepresentation() + " used");
            }
            case "attack" -> {
                target.attackAction();
                return Text.of(target.getNameRepresentation() + " attacked");
            }
            case "interact" -> {
                target.interactAction();
                return Text.of(target.getNameRepresentation() + " interacted");
            }
            default -> {
                return Text.of("Invalid interaction type").withStyle(ERROR_STYLE);
            }
        }
    }

    @Override
    public Text getHelpCommand() {
        return Text.of("Usage: /interact <target> [use|attack|interact]")
                .append("\n")
                .append("Executes a command as the specified target entity");
    }
}
