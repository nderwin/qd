package com.github.nderwin.qd.control;

import jakarta.annotation.PostConstruct;
import jakarta.enterprise.event.Event;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;

import module java.desktop;

@Singleton
public class ExitAction extends AbstractAction {

    @Inject
    I18n i18n;

    @Inject
    Event<ExitEvent> exitEvent;

    @PostConstruct
    public void init() {
        putValue(NAME, i18n.getMessage("menuitem.exit"));
        putValue(MNEMONIC_KEY, i18n.getMnemonic("menuitem.exit.mnemonic"));
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        exitEvent.fire(new ExitEvent());
    }

}
