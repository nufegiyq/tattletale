package tattletale;
import java.util.Map;
import org.geysermc.event.subscribe.Subscribe;
import org.geysermc.geyser.api.entity.custom.CustomEntityDefinition;
import org.geysermc.geyser.api.entity.data.GeyserEntityDataTypes;
import org.geysermc.geyser.api.event.java.ServerSpawnEntityEvent;
import org.geysermc.geyser.api.event.lifecycle.*;
import org.geysermc.geyser.api.extension.Extension;
import org.geysermc.geyser.api.util.Identifier;

/** Shows Bedrock players the two bodies, and lets the plugin tell them what has changed. */
public class TattletaleExtension implements Extension {
    private static final Identifier KID = Identifier.of("tattletale:tattletale"), MAMA = Identifier.of("tattletale:mama");
    private final Map<String, CustomEntityDefinition> bodies = Map.of("tattletale", CustomEntityDefinition.of(KID), "mama", CustomEntityDefinition.of(MAMA));

    @Subscribe public void onDefine(GeyserDefineEntitiesEvent e) { bodies.values().forEach(e::register); logger().info("The Tattletale and Mama are registered"); }
    @Subscribe public void onProperties(GeyserDefineEntityPropertiesEvent e) {
        System.getProperties().put("tattletale.mood", e.registerIntegerProperty(KID, Identifier.of("tattletale:mood"), 0, 2, 0));
        System.getProperties().put("tattletale.chase", e.registerBooleanProperty(MAMA, Identifier.of("tattletale:chase"), false));
    }
    @Subscribe public void onSpawn(ServerSpawnEntityEvent e) {
        if (System.getProperties().get("tattletale.ids") instanceof Map<?, ?> ids && ids.get(e.uuid()) instanceof String kind && bodies.get(kind) != null) { e.definition(bodies.get(kind)); e.preSpawnConsumer(z -> z.override(GeyserEntityDataTypes.SCALE, 1f)); }
    }
}
