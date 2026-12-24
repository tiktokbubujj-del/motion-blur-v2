package pl.nograin;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;

public class NoGrain implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        MotionBlur.init();
        ClientLifecycleEvents.CLIENT_STARTED.register(client -> {
            if (client.options.getMipmapLevels().getValue() == 4) return;
            client.options.getMipmapLevels().setValue(4);
            client.options.write();
            client.setMipmapLevels(4);
            client.reloadResourcesConcurrently();
        });
    }
}
