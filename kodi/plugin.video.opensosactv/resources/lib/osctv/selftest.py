# -*- coding: utf-8 -*-
"""Vývojářský průchod obrazovkami se snímky. Spustí se, když v profilu doplňku
leží soubor `selftest.run` (viz service.py). Snímky jdou do <profil>/selftest/.

Klávesy se posílají jako akce Kodi, takže se testuje i navigace ovladačem.
"""
import os
import shutil
import threading

import xbmc

from .kodi import log, profile_dir

STEPS = [
    ('wait', 14), ('shot', '01-home'),
    ('Right', 3), ('wait', 1.5), ('shot', '02-home-right'),
    ('Down', 1), ('wait', 1.5), ('shot', '03-home-row2'),
    ('Down', 1), ('wait', 1.5), ('shot', '04-home-row3'),
    ('Up', 2), ('wait', 1), ('Select', 1), ('wait', 8), ('shot', '05-detail'),
    ('Down', 1), ('wait', 2), ('shot', '06-detail-down'),
    ('Down', 2), ('wait', 2), ('shot', '06b-detail-down2'),
    ('Back', 1), ('wait', 1), ('shot', '07-detail-back'),
    ('Back', 1), ('wait', 2), ('Back', 1), ('wait', 1), ('shot', '08-rail'),
    ('Down', 1), ('Select', 1), ('wait', 7), ('shot', '09-movies'),
    ('Down', 1), ('Right', 2), ('wait', 1.5), ('shot', '10-movies-grid'),
    ('Back', 1), ('wait', 3), ('Right', 1), ('wait', 2), ('shot', '11-movies-chips'),
    ('Back', 1), ('wait', 2),
    ('serial', 6608), ('wait', 9), ('shot', '12-serial'),
    ('Down', 1), ('wait', 2), ('shot', '13-serial-episodes'),
    ('Down', 2), ('wait', 2), ('shot', '14-serial-episodes-2'),
    ('Back', 1), ('wait', 1.5), ('shot', '15-serial-back'),
    ('quit', 0),
]


def _run():
    out = os.path.join(profile_dir(), 'selftest')
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    monitor = xbmc.Monitor()
    for step, arg in STEPS:
        if monitor.abortRequested():
            return
        if step == 'wait':
            monitor.waitForAbort(arg)
        elif step == 'shot':
            path = os.path.join(out, arg + '.png')
            xbmc.executebuiltin('TakeScreenshot(%s,sync)' % path)
            log('selftest: %s, fokus %s, okno %s' % (arg, xbmc.getInfoLabel('System.CurrentControlID'), xbmc.getInfoLabel('System.CurrentWindow')))
            monitor.waitForAbort(1)
        elif step == 'serial':
            xbmc.executebuiltin('RunScript(plugin.video.opensosactv,serial,%s)' % arg)
        elif step == 'quit':
            log('selftest: hotovo')
            xbmc.executebuiltin('Quit')
        else:
            for _ in range(arg):
                xbmc.executebuiltin('Action(%s)' % step)
                monitor.waitForAbort(0.4)


def start():
    t = threading.Thread(target=_run)
    t.daemon = True
    t.start()
