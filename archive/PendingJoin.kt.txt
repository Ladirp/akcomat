package cz.akcomat

import kotlinx.coroutines.flow.MutableStateFlow

/** Odkaz na připojení ke společnému košíku, se kterým byla aplikace otevřena. */
object PendingJoin {
    val link = MutableStateFlow<String?>(null)
}
