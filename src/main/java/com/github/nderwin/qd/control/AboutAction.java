package com.github.nderwin.qd.control;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import static javax.swing.Action.MNEMONIC_KEY;

import module java.desktop;

@Singleton
public class AboutAction extends AbstractAction {

    @Inject
    I18n i18n;

    @Inject
    Event<AboutEvent> aboutEvent;

    @PostConstruct
    public void init() {
        putValue(NAME, i18n.getMessage("menuitem.about"));
        putValue(MNEMONIC_KEY, i18n.getMnemonic("menuitem.about.mnemonic"));
    }

    @Override
    public void actionPerformed(final ActionEvent e) {
        aboutEvent.fire(new AboutEvent());
    }

}
