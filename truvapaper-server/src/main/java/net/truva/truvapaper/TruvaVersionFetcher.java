package net.truva.truvapaper;

import com.destroystokyo.paper.util.VersionFetcher;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;

/**
 * Leaf compares the build number with its own builds and offers a Leaf download. Our numbers are not
 * Leaf's, so /version only shows where our builds are.
 */
public final class TruvaVersionFetcher implements VersionFetcher {

    private static final String RELEASES = "https://github.com/emirercan3459/TruvaPaper/releases";

    @Override
    public long getCacheTime() {
        return 720000;
    }

    @Override
    public Component getVersionMessage() {
        return Component.text("TruvaPaper builds: ")
            .append(Component.text(RELEASES, NamedTextColor.GOLD).clickEvent(ClickEvent.openUrl(RELEASES)));
    }
}
