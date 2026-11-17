package com.github.nderwin.qd.editor.boundary;

import com.github.nderwin.qd.control.I18n;
import com.github.nderwin.qd.editor.control.OpenDocumentEvent;
import com.github.nderwin.qd.spi.boundary.UIListener;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.Optional;
import org.kordamp.ikonli.bootstrapicons.BootstrapIcons;
import org.kordamp.ikonli.swing.FontIcon;

import module java.desktop;

@Singleton
public class OpenAction extends AbstractAction implements UIListener {

    @Inject
    I18n i18n;

    @Inject
    Event<OpenDocumentEvent> openDocEvent;

    @PostConstruct
    public void init() {
        putValue(NAME, i18n.getMessage("menuitem.open"));
        putValue(MNEMONIC_KEY, i18n.getMnemonic("menuitem.open.mnemonic"));
        putValue(ACCELERATOR_KEY, i18n.getAccelerator("menuitem.open.accelerator"));
        var icon = FontIcon.of(BootstrapIcons.FOLDER2_OPEN, 16);
        putValue(SMALL_ICON, icon);
        putValue(LARGE_ICON_KEY, icon);
        putValue(SHORT_DESCRIPTION, i18n.getMessage("menuitem.open"));
    }

    @Override
    public void actionPerformed(final ActionEvent e) {
        openDocEvent.fire(new OpenDocumentEvent());
    }

    @Override
    public Optional<FontIcon> getSmallIcon() {
        return Optional.of((FontIcon) getValue(SMALL_ICON));
    }

    @Override
    public Optional<FontIcon> getLargeIcon() {
        return Optional.of((FontIcon) getValue(LARGE_ICON_KEY));
    }

}
