package ch.orellbuehler.acolyte.session

val Account.plainAccountPage: Boolean get() = role != Role.OWNER && role != Role.ADMIN
