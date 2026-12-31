package app.glaida.data

import org.robolectric.RuntimeEnvironment

/** What this text says in English. Only for tests that run with Robolectric. */
fun UiText.english(): String = resolve(RuntimeEnvironment.getApplication().resources)
