package de.breadcrumbz.app.domain.model

/** Art der waagerechten Zeitleiste. Der Name wird gespeichert: nie umbenennen. */
enum class TimelineStyle(val label: String, val description: String) {
    KLASSISCH("Klassisch", "Tage mit Lesezeichen, alles hängt an der Linie"),
    FILMSTREIFEN("Filmstreifen", "Große Bilder ohne Lücken, Einträge als Texttafeln"),
    LUPE("Lupe", "Eins groß in der Mitte, der Rest als kleine Perlen"),
}
