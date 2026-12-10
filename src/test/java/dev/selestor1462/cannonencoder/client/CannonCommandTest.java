package dev.selestor1462.cannonencoder.client;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContextBuilder;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CannonCommandTest {
    @Test
    void parsesManualAnchorWithZeroOrNegativeHeight() {
        for (int y : new int[]{0, -12}) {
            var context = parse("cannon anchor set 30 " + y + " 22");
            assertEquals(30, context.getArguments().get("x").getResult());
            assertEquals(y, context.getArguments().get("y_or_z").getResult());
            assertEquals(22, context.getArguments().get("z").getResult());
        }
    }

    @Test
    void keepsTheTwoCoordinateAndHereForms() {
        var horizontal = parse("cannon anchor set 30 22");
        assertEquals(30, horizontal.getArguments().get("x").getResult());
        assertEquals(22, horizontal.getArguments().get("y_or_z").getResult());
        assertFalse(horizontal.getArguments().containsKey("z"));
        assertTrue(parse("cannon anchor set here").getArguments().isEmpty());
    }

    private static CommandContextBuilder<FabricClientCommandSource> parse(String command) {
        var dispatcher = new CommandDispatcher<FabricClientCommandSource>();
        CannonCommand.register(dispatcher, null, null, null, null, null);
        var parsed = dispatcher.parse(command, (FabricClientCommandSource) null);
        assertFalse(parsed.getReader().canRead());
        assertNotNull(parsed.getContext().getCommand());
        return parsed.getContext();
    }
}
