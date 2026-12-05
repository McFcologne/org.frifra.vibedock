// Language switch (German / English), same mechanism as PlcDock. The page is translated in the browser from this
// table; texts without an entry stay English. The choice is kept in this browser (localStorage "lang").
const DE = {
  // Chrome
  'Administration': 'Administration', 'Overview': 'Übersicht', 'Devices': 'Geräte', 'Display': 'Display', 'Data sources': 'Datenquellen', 'Settings': 'Einstellungen',
  '☾ Dark': '☾ Dunkel', '☀ Light': '☀ Hell', 'Sign out': 'Abmelden', 'Settings saved.': 'Einstellungen gespeichert.', 'development': 'Entwicklung',
  'README': 'README', 'Manual (PDF)': 'Handbuch (PDF)', 'Manual': 'Handbuch', 'Licenses & notices': 'Lizenzen & Hinweise', 'Project information': 'Projektinformationen', 'Switch language': 'Sprache wechseln',
  // Overview
  'Usage, connections and your displays at a glance.': 'Nutzung, Verbindungen und deine Displays auf einen Blick.', 'Refresh': 'Aktualisieren', 'Default display': 'Standard-Display',
  'As shown on the VibeDock': 'So zeigt es der VibeDock', 'Edit design': 'Design bearbeiten', 'Manage devices →': 'Geräte verwalten →', 'No device paired yet.': 'Noch kein Gerät gekoppelt.',
  'Pair one under': 'Ein Gerät koppeln unter', 'Updating': 'Aktualisiert', 'Update': 'Aktualisieren', 'Legacy device delivery': 'Übermittlung an ältere Geräte',
  // Login / error
  'Sign in': 'Anmelden', 'Sign in · VibeDock': 'Anmelden · VibeDock', 'Invalid username or password.': 'Benutzername oder Passwort ungültig.',
  'Your session has expired or the password has changed. Please sign in again.': 'Deine Sitzung ist abgelaufen oder das Passwort wurde geändert. Bitte neu anmelden.',
  'You have been signed out.': 'Du wurdest abgemeldet.', 'Username': 'Benutzername', 'Password': 'Passwort', 'Stay signed in': 'Angemeldet bleiben',
  'Remember this browser for 30 days. Renewed automatically while you use VibeDock.': 'Diesen Browser 30 Tage merken. Wird automatisch verlängert, solange du VibeDock nutzt.',
  'Error · VibeDock': 'Fehler · VibeDock', 'Error': 'Fehler', 'Something went wrong': 'Etwas ist schiefgelaufen',
  'This page needs a sign-in, or the form was sent with an expired session (for example after a server restart). Sign in again and repeat the step.': 'Diese Seite braucht eine Anmeldung, oder das Formular wurde mit einer abgelaufenen Sitzung gesendet (zum Beispiel nach einem Server-Neustart). Neu anmelden und den Schritt wiederholen.',
  'There is no page at this address. The overview opens in 3 seconds.': 'Unter dieser Adresse gibt es keine Seite. Die Übersicht öffnet sich in 3 Sekunden.',
  'The server could not handle the request. The server log (': 'Der Server konnte die Anfrage nicht verarbeiten. Das Server-Log (', 'in the data directory) has the details.': 'im Datenverzeichnis) enthält die Einzelheiten.',
  'Back to the administration': 'Zurück zur Administration',
  // Licenses
  'Components included in this VibeDock build.': 'Bestandteile dieses VibeDock-Builds.', 'Version': 'Version', 'Project README': 'Projekt-README', 'Licensed under the': 'Lizenziert unter der',
  'Apache License 2.0': 'Apache-Lizenz 2.0', 'Third-party components keep their own licenses, listed below.': 'Komponenten Dritter behalten ihre eigenen Lizenzen, siehe unten.',
  'Java dependencies': 'Java-Abhängigkeiten', 'Generated during the build from the resolved runtime dependencies, including transitive dependencies. Test dependencies are excluded. Missing declarations remain visible in the report.': 'Beim Build aus den aufgelösten Laufzeit-Abhängigkeiten erzeugt, einschließlich transitiver. Test-Abhängigkeiten sind ausgenommen. Fehlende Angaben bleiben im Bericht sichtbar.',
  'License report unavailable. Build the server with Maven to generate it.': 'Lizenzbericht nicht verfügbar. Den Server mit Maven bauen, um ihn zu erzeugen.', 'Container components & artwork': 'Container-Komponenten & Grafiken',
  'Generated from installed package metadata and notice files when the Docker image is built. Open a component to read its bundled notices.': 'Beim Bauen des Docker-Images aus Paket-Metadaten und Hinweisdateien erzeugt. Eine Komponente öffnen, um ihre Hinweise zu lesen.',
  'No container inventory is available in this local installation. The Docker build adds the installed login clients, Twemoji artwork, Java runtime and system package notices automatically.': 'In dieser lokalen Installation gibt es keine Container-Inventur. Der Docker-Build ergänzt automatisch die Hinweise der Login-Clients, der Twemoji-Grafiken, der Java-Laufzeit und der Systempakete.',
  'Read notices': 'Hinweise lesen',
  // Settings
  'Network, API access, sign-in and server storage.': 'Netzwerk, API-Zugriff, Anmeldung und Server-Speicher.', 'Network': 'Netzwerk', 'Access': 'Zugang', 'Data': 'Daten',
  'Internal address (LAN)': 'Interne Adresse (LAN)', 'External address (optional, e.g. a public host name)': 'Externe Adresse (optional, z. B. ein öffentlicher Hostname)',
  'Fallback poll interval in seconds (10–3600)': 'Ersatz-Abfrageintervall in Sekunden (10–3600)', 'Save network settings': 'Netzwerk-Einstellungen speichern',
  'Administration sign-in': 'Anmeldung der Administration', 'User name': 'Benutzername', 'New password': 'Neues Passwort', 'At least 8 characters': 'Mindestens 8 Zeichen',
  'Back to ADMIN_PASSWORD': 'Zurück zu ADMIN_PASSWORD', 'Save': 'Speichern', 'Read-only API access': 'Schreibgeschützter API-Zugriff',
  'Allowed source addresses': 'Erlaubte Quelladressen', 'This browser as seen by the server:': 'Dieser Browser aus Sicht des Servers:',
  'Legacy connection to manually configured devices': 'Alte Verbindung zu manuell eingerichteten Geräten', 'New pairing token': 'Neues Kopplungs-Token', 'Remove stored pairing token': 'Gespeichertes Kopplungs-Token entfernen',
  'Enable periodic display delivery to this device': 'Regelmäßige Display-Übermittlung an dieses Gerät aktivieren', 'Save access settings': 'Zugangs-Einstellungen speichern',
  'Hardware display colors': 'Farben der Hardware-Displays', 'Maximum width': 'Maximale Breite', 'Maximum height': 'Maximale Höhe', 'Colors': 'Farben', 'Order': 'Reihenfolge', 'Full colors': 'Volle Farben',
  'Add rule': 'Regel hinzufügen', 'Restore defaults': 'Standard wiederherstellen', 'Save color rules': 'Farbregeln speichern', 'Retention': 'Aufbewahrung', 'Metrics, days': 'Messwerte, Tage', 'Device logs, days': 'Geräte-Logs, Tage',
  'Storage': 'Speicher', 'Data directory:': 'Datenverzeichnis:', '· logs in': '· Logs in', 'Move rule up': 'Regel nach oben', 'Move rule down': 'Regel nach unten', 'Remove rule': 'Regel entfernen',
  'The first matching size rule applies. Both dimensions must fit. Displays without a matching rule use full colors. Web displays and browser previews always keep full colors.': 'Es gilt die erste passende Größenregel. Beide Maße müssen passen. Displays ohne passende Regel nutzen volle Farben. Web-Displays und Browser-Vorschauen behalten immer volle Farben.',
  // Sources
  'Connect provider accounts and choose their display names.': 'Anbieter-Konten verbinden und ihre Anzeigenamen wählen.', 'Export': 'Exportieren', 'Import': 'Importieren', 'Add data source': 'Datenquelle hinzufügen',
  'Export data sources': 'Datenquellen exportieren', 'Password (at least 10 characters)': 'Passwort (mindestens 10 Zeichen)', 'Repeat password': 'Passwort wiederholen', 'Download export': 'Export herunterladen',
  'Import data sources': 'Datenquellen importieren', 'Export file': 'Exportdatei', 'Open export': 'Export öffnen', 'How to import': 'Art des Imports', 'Add to the current sources': 'Zu den aktuellen Quellen hinzufügen',
  'Replace all current sources': 'Alle aktuellen Quellen ersetzen', 'Type': 'Typ', 'Name on the display': 'Name auf dem Display', 'No data source yet.': 'Noch keine Datenquelle.', 'Add one above.': 'Oben eine hinzufügen.',
  'Paused': 'Pausiert', 'Sign-in': 'Anmeldung', 'Updates': 'Aktualisierungen', 'Provider account': 'Anbieter-Konto', 'Manage': 'Verwalten', 'Open sign-in page': 'Anmeldeseite öffnen', 'One-time code:': 'Einmalcode:',
  'Copy code': 'Code kopieren', 'Complete sign-in': 'Anmeldung abschließen', 'Admin API key': 'Admin-API-Schlüssel', 'Remove stored key': 'Gespeicherten Schlüssel entfernen', 'Member e-mail': 'E-Mail des Mitglieds',
  'Enter token manually (optional)': 'Token manuell eingeben (optional)', 'Remove stored token': 'Gespeichertes Token entfernen', 'Pause data source': 'Datenquelle pausieren', 'Remove data source': 'Datenquelle entfernen',
  'Save data sources': 'Datenquellen speichern', 'Update interval': 'Aktualisierungsintervall', 'Dynamic': 'Dynamisch', 'Mode': 'Modus', 'Fixed': 'Fest', 'Shortest, minutes': 'Kürzestes, Minuten', 'Longest, minutes': 'Längstes, Minuten',
  'Save update interval': 'Intervall speichern', 'e.g. Work account': 'z. B. Arbeitskonto', 'Start the sign-in in your browser. Credentials are saved automatically.': 'Anmeldung im Browser starten. Die Zugangsdaten werden automatisch gespeichert.',
  // Design
  'Display design': 'Display-Design', 'One editor for the default and device-specific designs.': 'Ein Editor für das Standard-Design und gerätespezifische Designs.', 'Design for': 'Design für',
  'All devices · default design': 'Alle Geräte · Standard-Design', 'Loading designs…': 'Designs werden geladen…', 'Default design': 'Standard-Design', 'Applies to devices using the default.': 'Gilt für Geräte, die den Standard nutzen.',
  'Custom design': 'Eigenes Design', 'Content': 'Inhalt', 'Usage monitor': 'Nutzungsanzeige', 'Photos': 'Fotos', 'Add photos': 'Fotos hinzufügen', 'Each photo': 'Jedes Foto', '10 seconds': '10 Sekunden', '30 seconds': '30 Sekunden',
  '1 minute': '1 Minute', '5 minutes': '5 Minuten', '15 minutes': '15 Minuten', '1 hour': '1 Stunde', 'Shuffle': 'Zufällige Reihenfolge', 'Only at certain times': 'Nur zu bestimmten Zeiten', 'From': 'Von', 'To': 'Bis',
  'Band arrangement · Use ↑ ↓ or drag to reorder': 'Anordnung der Bänder · Mit ↑ ↓ oder Ziehen umsortieren', 'On tall screens': 'Auf hohen Bildschirmen', 'Spread the bands evenly': 'Bänder gleichmäßig verteilen', 'Bands at the top': 'Bänder oben',
  'Icon': 'Symbol', 'Emoticon': 'Emoticon', 'Theme default': 'Standard des Themes', 'Theme catalog icon': 'Katalog-Symbol des Themes', 'Icon from theme': 'Symbol aus dem Theme', 'Weather location': 'Wetter-Ort',
  'Preview': 'Vorschau', 'Same renderer and image format as your device.': 'Gleicher Renderer und gleiches Bildformat wie dein Gerät.', 'Simulate battery': 'Batterie simulieren', 'Level unknown': 'Stand unbekannt',
  'Appearance': 'Erscheinungsbild', 'Style / theme': 'Stil / Theme', 'Applies to the usage monitor.': 'Gilt für die Nutzungsanzeige.', 'Browse all themes': 'Alle Themes ansehen', 'Themes': 'Themes', 'Import theme': 'Theme importieren',
  'Copy ID': 'ID kopieren', 'Copy name': 'Namen kopieren', 'Install theme': 'Theme installieren', 'Update existing': 'Vorhandenes aktualisieren', 'Install independent copy': 'Unabhängige Kopie installieren', 'Cancel': 'Abbrechen',
  'Loading…': 'Lädt…', 'Quick picks': 'Schnellauswahl', 'All emoji': 'Alle Emoji', 'Use default': 'Standard verwenden', 'None': 'Keine', 'Close': 'Schließen', 'What the display shows': 'Was das Display zeigt',
  'Choose mood emoji': 'Stimmungs-Emoji wählen', 'City or latitude, longitude': 'Stadt oder Breite, Länge', 'Battery level': 'Batteriestand', 'Choose an emoji': 'Emoji wählen', 'Search emoji': 'Emoji suchen',
  'Choose an emoji or None.': 'Ein Emoji oder „Keine“ wählen.', 'Include agent guide in exports': 'Agenten-Anleitung in Exporte aufnehmen',
  // Devices
  'Manage paired displays and their design assignments.': 'Gekoppelte Displays und ihre Design-Zuordnung verwalten.', 'Update all': 'Alle aktualisieren', 'Add web display': 'Web-Display hinzufügen', 'Pair device': 'Gerät koppeln',
  'Enter the IP address and 6-digit pairing code shown on your display.': 'IP-Adresse und 6-stelligen Kopplungscode eingeben, die das Display anzeigt.', 'Device IP': 'Geräte-IP', 'Pairing code': 'Kopplungscode',
  'Name (optional)': 'Name (optional)', 'Board': 'Board', 'Device port': 'Geräte-Port', 'HTTP port of the device': 'HTTP-Port des Geräts', 'Only pair': 'Nur koppeln', 'Name': 'Name', 'Display type': 'Display-Typ',
  'Reload every': 'Neu laden alle', '1 min': '1 Min.', '5 min': '5 Min.', 'Create links': 'Links erzeugen', 'Web display': 'Web-Display', 'every': 'alle', 'Page': 'Seite', 'PNG': 'PNG', 'External address': 'Externe Adresse',
  'IP': 'IP', 'known after its first pull': 'bekannt nach der ersten Abfrage', 'untested board': 'ungetestetes Board', 'Pair again': 'Erneut koppeln', 'Update via USB': 'Per USB aktualisieren',
  'Latest version installed': 'Neueste Version installiert', 'Orientation': 'Ausrichtung', 'Battery power saving': 'Batterie-Sparmodus', 'Battery level (learned)': 'Batteriestand (gelernt)', 'New links': 'Neue Links',
  'Voltage-based estimate · this display only. 1S Li-ion/LiPo cells only; not battery management.': 'Spannungsbasierte Schätzung · nur dieses Display. Nur 1S-Li-Ion/LiPo-Zellen; kein Batteriemanagement.', 'Established': 'Etabliert', 'Learning': 'Lernt', 'Empty': 'Leer', 'Offline': 'Offline', 'External power': 'Externe Stromversorgung', 'Calibration': 'Kalibrierung', 'Reset learning': 'Lernstand zurücksetzen', 'Reset the learned level for this display? Confirmed discharges from before now will no longer count.': 'Den gelernten Stand für dieses Display zurücksetzen? Bestätigte Entladungen von vorher zählen dann nicht mehr.', "The voltage curve and the discharges it rests on are on this display's": 'Die Spannungskurve und die Entladungen, auf denen sie beruht, stehen auf der Messwerte-Seite dieses Displays', 'metrics page': 'Messwerte-Seite', "Green areas marked Learned from: the confirmed discharges the learned battery level's curve rests on (up to the last four).": 'Grüne Bereiche markiert als Gelernt aus: die bestätigten Entladungen, auf denen die Kurve des gelernten Batteriestands beruht (bis zu den letzten vier).',
  'Reorder': 'Umsortieren', 'Rename': 'Umbenennen', 'Force refresh': 'Aktualisierung erzwingen', 'Force refresh: redraw the whole screen now': 'Aktualisierung erzwingen: ganzen Bildschirm jetzt neu zeichnen',
  'Copy link': 'Link kopieren', 'Copy page link': 'Seitenlink kopieren', 'Open page': 'Seite öffnen', 'Copy image link': 'Bildlink kopieren', 'Open image': 'Bild öffnen', 'Remove device': 'Gerät entfernen',
  'New secret: the old links stop working': 'Neues Geheimnis: die alten Links funktionieren nicht mehr', 'Memory, Wi-Fi signal and battery voltage of this display': 'Speicher, WLAN-Signal und Batteriespannung dieses Displays',
  'Display logs over USB or the network': 'Display-Logs per USB oder Netzwerk', 'Pair over': 'Koppeln über', 'Drag the card to reorder it (or use the arrow keys here)': 'Karte ziehen zum Umsortieren (oder hier die Pfeiltasten nutzen)',
  'Can it play Doom?': 'Kann es Doom spielen?', 'can it play doom?': 'kann es Doom spielen?',
  // Logs / metrics
  'Logs': 'Logs', 'Troubleshooting': 'Fehlersuche', 'Metrics': 'Messwerte', 'Read log over the network': 'Log über das Netzwerk lesen', 'No logs saved yet.': 'Noch keine Logs gespeichert.', 'Key figures': 'Kennzahlen',
  'Read': 'Gelesen', 'Firmware': 'Firmware', 'Lowest free': 'Niedrigster freier', 'Free after TLS': 'Frei nach TLS', 'TLS stack': 'TLS-Stack', 'Slowest full picture': 'Langsamstes volles Bild', 'Pictures': 'Bilder',
  'Wi-Fi': 'WLAN', 'time': 'Zeit', 'USB': 'USB', 'Server lines': 'Server-Zeilen', 'Download': 'Herunterladen', 'Show log': 'Log anzeigen', 'Delete this log': 'Dieses Log löschen', 'All metrics': 'Alle Messwerte',
  'Export ▾': 'Exportieren ▾', 'CSV': 'CSV', 'Excel (.xlsx)': 'Excel (.xlsx)', 'range': 'Bereich', 'Older': 'Älter', 'Newer': 'Neuer', 'Memory': 'Speicher', 'Free': 'Frei', 'Largest block': 'Größter Block',
  'Wi-Fi signal': 'WLAN-Signal', 'Battery voltage': 'Batteriespannung', 'Measured': 'Gemessen', 'Smoothed': 'Geglättet', 'Samples': 'Messpunkte', 'Time': 'Zeit', 'Free kB': 'Frei kB', 'Lowest kB': 'Min. kB', 'Block kB': 'Block kB',
  'After TLS kB': 'Nach TLS kB', 'TLS stack kB': 'TLS-Stack kB', 'Picture s': 'Bild s', 'Wi-Fi dBm': 'WLAN dBm', 'Drops': 'Aussetzer', 'Battery mV': 'Batterie mV', 'Bright %': 'Hell %', 'Active': 'Aktiv', 'Dimmed': 'Gedimmt', 'Period': 'Zeitraum',
  'No samples in this period. A display that is off or asleep sends none.': 'Keine Messpunkte in diesem Zeitraum. Ein ausgeschaltetes oder schlafendes Display sendet keine.',
  // Color preview
  'Live color comparison': 'Live-Farbvergleich', 'Color settings': 'Farbeinstellungen', 'Automatic': 'Automatisch', 'Lossless': 'Verlustfrei', 'Original': 'Original', '256 colors': '256 Farben', '64 colors': '64 Farben', '32 colors': '32 Farben',
  'Allow quality fallback': 'Qualitäts-Rückfall erlauben', 'Loading current images…': 'Aktuelle Bilder werden geladen…', 'Refresh live data': 'Live-Daten aktualisieren', 'Theme comparison': 'Theme-Vergleich', 'Current server data': 'Aktuelle Server-Daten',
  // TLS / pairing dialog
  'Checking external HTTPS pin …': 'Externer HTTPS-Pin wird geprüft …', 'Check pin again': 'Pin erneut prüfen', 'Certificate details': 'Zertifikatsdetails', 'Subject': 'Inhaber', 'Issuer': 'Aussteller', 'Valid from': 'Gültig ab',
  'Valid until': 'Gültig bis', 'TLS version': 'TLS-Version', 'Pair this device now?': 'Dieses Gerät jetzt koppeln?', 'Pair now': 'Jetzt koppeln', 'Not now': 'Jetzt nicht', 'Refresh networks': 'Netzwerke aktualisieren',
  'Choose a network …': 'Netzwerk wählen …', 'Wi-Fi password': 'WLAN-Passwort', 'Send to the display': 'An das Display senden', 'Search networks …': 'Netzwerke suchen …', 'Search networks': 'Netzwerke suchen',
  // Firmware (short)
  'VibeDock firmware': 'VibeDock-Firmware', 'Device firmware': 'Geräte-Firmware', '← Devices': '← Geräte', '← Firmware': '← Firmware', 'No firmware in this installation yet.': 'In dieser Installation ist noch keine Firmware vorhanden.',
  'Check now': 'Jetzt prüfen', 'File': 'Datei', 'Size': 'Größe', 'Address': 'Adresse', 'Device': 'Gerät', 'Installed': 'Installiert', 'Current': 'Aktuell', 'Pair again for Wi-Fi updates': 'Für WLAN-Updates erneut koppeln',
  'Install over USB': 'Per USB installieren', 'Firmware sources': 'Firmware-Quellen', 'Last check:': 'Letzte Prüfung:', 'off': 'aus', 'trusted': 'vertraut', 'USB only': 'nur USB', 'tags': 'Tags', 'every tag': 'jeder Tag',
  'Newest downloaded': 'Neueste geladen', 'Last check': 'Letzte Prüfung', 'not yet': 'noch nicht', 'ok': 'ok', 'Remove': 'Entfernen', 'Allow updates over Wi-Fi': 'Updates über WLAN erlauben', 'Trust this source': 'Dieser Quelle vertrauen',
  'Add a source': 'Quelle hinzufügen', 'GitHub repository': 'GitHub-Repository', 'Tag prefix of the releases': 'Tag-Präfix der Releases', 'Add source': 'Quelle hinzufügen', 'Held': 'Festgehalten', 'Use the newest again': 'Wieder die neueste nutzen',
  'Request firmware for a new board': 'Firmware für ein neues Board anfragen', 'The board': 'Das Board', 'Create the package': 'Paket erstellen', 'Read from the board': 'Vom Board lesen', 'Notes': 'Notizen', 'Report': 'Bericht', 'Chip': 'Chip',
  'Flash (MB)': 'Flash (MB)', 'Product page *': 'Produktseite *', 'Name *': 'Name *', 'Show': 'Anzeigen',
  'Fetch, pack and download': 'Laden, packen und herunterladen', 'Joystick': 'Joystick', 'Back': 'Zurück',
};

function uiLang() {
  let stored = null;
  try { stored = localStorage.getItem('lang'); } catch (e) { /* storage blocked */ }
  if (stored === 'de' || stored === 'en') return stored;
  return (navigator.language || 'en').toLowerCase().startsWith('de') ? 'de' : 'en';
}

function vdT(text, ...args) {
  let out = uiLang() === 'de' && DE[text] !== undefined ? DE[text] : text;
  args.forEach((value, i) => { out = out.replaceAll('{' + i + '}', value); });
  return out;
}
window.vdT = vdT;

function translatePage() {
  document.documentElement.lang = uiLang();
  document.querySelectorAll('[data-lang-toggle]').forEach(button => {
    button.textContent = uiLang() === 'de' ? 'EN' : 'DE';
    button.title = vdT('Switch language');
    button.addEventListener('click', () => {
      try { localStorage.setItem('lang', uiLang() === 'de' ? 'en' : 'de'); } catch (e) { /* storage blocked */ }
      location.reload();
    });
  });
  if (uiLang() !== 'de') return;
  const norm = s => s.replace(/\s+/g, ' ').trim();
  const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
  const nodes = [];
  while (walker.nextNode()) nodes.push(walker.currentNode);
  nodes.forEach(node => {
    const parent = node.parentElement;
    if (!parent || ['SCRIPT', 'STYLE', 'CODE', 'PRE'].includes(parent.tagName)) return;
    const key = norm(node.nodeValue);
    if (key && DE[key] !== undefined) node.nodeValue = node.nodeValue.replace(node.nodeValue.trim(), DE[key]);
  });
  document.querySelectorAll('[placeholder],[title],[aria-label]').forEach(el => {
    ['placeholder', 'title', 'aria-label'].forEach(attr => {
      const value = el.getAttribute(attr);
      if (value && DE[value.trim()] !== undefined) el.setAttribute(attr, DE[value.trim()]);
    });
  });
  const title = norm(document.title);
  const page = title.match(/^(.*) · VibeDock$/);
  if (page && DE[page[1]] !== undefined) document.title = DE[page[1]] + ' · VibeDock';
  else if (DE[title] !== undefined) document.title = DE[title];
}

document.addEventListener('DOMContentLoaded', translatePage);
