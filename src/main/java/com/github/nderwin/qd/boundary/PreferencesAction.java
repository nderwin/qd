package com.github.nderwin.qd.boundary;

import com.github.nderwin.qd.control.I18n;
import jakarta.annotation.PostConstruct;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import static javax.swing.Action.MNEMONIC_KEY;
import static javax.swing.Action.NAME;

import module java.desktop;

@Singleton
public class PreferencesAction extends AbstractAction {

    @Inject
    I18n i18n;

    @Inject
    Event<PreferencesEvent> preferencesEvent;

    @PostConstruct
    public void init() {
        putValue(NAME, i18n.getMessage("menuitem.preferences"));
        putValue(MNEMONIC_KEY, i18n.getMnemonic("menuitem.preferences.mnemonic"));
    }

    @Override
    public void actionPerformed(final ActionEvent e) {
        preferencesEvent.fire(new PreferencesEvent());
    }

}
