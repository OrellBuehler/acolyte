package ch.orellbuehler.acolyte.tv

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.input.ImeAction
import androidx.navigation.compose.rememberNavController
import ch.orellbuehler.acolyte.AcolyteSdk
import ch.orellbuehler.acolyte.api.model.PartView
import ch.orellbuehler.acolyte.feature.discover.BrowseGridState
import ch.orellbuehler.acolyte.feature.discover.CardKind
import ch.orellbuehler.acolyte.feature.discover.DiscoverCard
import ch.orellbuehler.acolyte.feature.discover.PeopleBrowseState
import ch.orellbuehler.acolyte.feature.discover.SearchResults
import ch.orellbuehler.acolyte.feature.discover.SearchScope
import ch.orellbuehler.acolyte.feature.discover.SearchState
import ch.orellbuehler.acolyte.nav.Section
import ch.orellbuehler.acolyte.session.Account
import ch.orellbuehler.acolyte.session.MemoryStore
import ch.orellbuehler.acolyte.session.Role
import ch.orellbuehler.acolyte.session.SignInMethod
import ch.orellbuehler.acolyte.tv.components.TvActionButton
import ch.orellbuehler.acolyte.tv.components.TvTextField
import ch.orellbuehler.acolyte.tv.nav.LocalTvNavigator
import ch.orellbuehler.acolyte.tv.nav.LocalTvSignOut
import ch.orellbuehler.acolyte.tv.nav.TvMainTabs
import ch.orellbuehler.acolyte.tv.nav.TvNavigator
import ch.orellbuehler.acolyte.tv.nav.TvSections
import ch.orellbuehler.acolyte.tv.nav.TvTabSelection
import ch.orellbuehler.acolyte.tv.search.TvSearchActions
import ch.orellbuehler.acolyte.tv.search.TvSearchContent
import ch.orellbuehler.acolyte.tv.theme.TvColors
import ch.orellbuehler.acolyte.tv.theme.TvTheme
import ch.orellbuehler.acolyte.ui.LocalSdk
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.test.assertEquals

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi")
class TvKeyboardTest {
    @get:Rule
    val compose = createAndroidComposeRule<ComponentActivity>()

    private class Keyboard : SoftwareKeyboardController {
        var hidden = 0

        override fun show() = Unit

        override fun hide() {
            hidden++
        }
    }

    private val sdk = AcolyteSdk(MemoryStore(), "test")
    private val keyboard = Keyboard()
    private val calls = mutableListOf<String>()
    private lateinit var focus: FocusManager

    private val account =
        Account(
            serverUrl = "http://holyarrs.local:6262",
            serverName = "holyarrs.local",
            method = SignInMethod.PASSWORD,
            userId = 1,
            userName = "anna",
            displayName = "Anna",
            role = Role.OWNER,
            permissions = emptyList(),
            parts = emptyList<PartView>(),
            serverVersion = null,
            avatarPath = null,
            mustSetUpTwoFactor = false,
            isKid = false,
            safeMode = false,
        )

    private val selection = TvTabSelection(TvSections.tabs(account), Section.SEARCH)

    private val searchActions =
        TvSearchActions(
            type = { calls += "type-$it" },
            submit = { calls += "submit-$it" },
            selectScope = {},
            setOnlyLibrary = {},
            clearRecents = {},
            loadSection = {},
            selectPeople = {},
            morePeople = {},
        )

    private val searchState =
        SearchState(
            query = "harbour",
            scopes = listOf(SearchScope.ALL, SearchScope.PEOPLE, SearchScope.MOVIE, SearchScope.SHOW),
            results =
                SearchResults(
                    searched = "harbour",
                    movies =
                        (1..6).map {
                            DiscoverCard(
                                "m$it",
                                CardKind.MOVIE,
                                tmdb = "m$it",
                                titleId = 0,
                                name = "Movie $it",
                                year = 2024,
                            )
                        },
                ),
        )

    private fun show(content: @Composable () -> Unit) {
        compose.setContent {
            focus = LocalFocusManager.current
            val nav = rememberNavController()
            val navigator = remember { TvNavigator(account, nav, selection) }
            TvTheme {
                CompositionLocalProvider(
                    LocalSdk provides sdk,
                    LocalTvNavigator provides navigator,
                    LocalTvSignOut provides {},
                    LocalSoftwareKeyboardController provides keyboard,
                ) {
                    Box(Modifier.fillMaxSize().background(TvColors.background)) { content() }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun showSearch() {
        show {
            TvMainTabs(account, selection) {
                if (it == Section.SEARCH) TvSearchContent(searchState, BrowseGridState(), PeopleBrowseState(), searchActions)
            }
        }
        field().requestFocus()
        compose.waitForIdle()
        field().assertIsFocused()
    }

    private fun showField(imeAction: ImeAction) {
        show {
            var text by remember { mutableStateOf("harbour") }
            BackHandler { calls += "back" }
            Column {
                TvTextField(text, { text = it }, "Hint", imeAction = imeAction, onAction = { calls += "action" })
                TvActionButton("Below", {})
            }
        }
        field().requestFocus()
        compose.waitForIdle()
    }

    private fun field() = compose.onNode(hasSetTextAction())

    private fun searchTab() =
        compose.onNode(
            isFocused() and (hasContentDescription("Search") or hasAnyDescendant(hasContentDescription("Search"))),
        )

    private fun press(code: Int) {
        compose.runOnUiThread {
            val window = compose.activity.window.decorView
            listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
                val event = KeyEvent(action, code)
                if (!window.dispatchKeyEventPreIme(event)) compose.activity.dispatchKeyEvent(event)
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun searchKeySubmitsClosesTheKeyboardAndMovesToTheResults() {
        showSearch()
        field().performImeAction()
        compose.waitForIdle()
        assertEquals(listOf("submit-harbour"), calls)
        assertEquals(1, keyboard.hidden)
        field().assertIsNotFocused()
        assertEquals(Section.SEARCH, selection.current)
    }

    @Test
    fun backClosesTheKeyboardAndStaysOnSearch() {
        showSearch()
        press(KeyEvent.KEYCODE_BACK)
        assertEquals(1, keyboard.hidden)
        field().assertIsNotFocused()
        assertEquals(Section.SEARCH, selection.current)
        press(KeyEvent.KEYCODE_BACK)
        assertEquals(1, keyboard.hidden)
        searchTab().assertExists()
        assertEquals(Section.SEARCH, selection.current)
        press(KeyEvent.KEYCODE_BACK)
        assertEquals(Section.HOME, selection.current)
    }

    @Test
    fun upFromTheSearchFieldKeepsTheTab() {
        showSearch()
        compose.runOnUiThread { focus.moveFocus(FocusDirection.Up) }
        compose.waitForIdle()
        searchTab().assertExists()
        assertEquals(Section.SEARCH, selection.current)
    }

    @Test
    fun goAndDoneCloseTheKeyboardAndKeepTheField() {
        showField(ImeAction.Go)
        field().performImeAction()
        compose.waitForIdle()
        assertEquals(listOf("action"), calls)
        assertEquals(1, keyboard.hidden)
        field().assertIsFocused()
    }

    @Test
    fun backInAFormClosesTheKeyboardBeforeItLeaves() {
        showField(ImeAction.Go)
        press(KeyEvent.KEYCODE_BACK)
        assertEquals(1, keyboard.hidden)
        assertEquals(emptyList(), calls)
        field().assertIsFocused()
        press(KeyEvent.KEYCODE_BACK)
        assertEquals(1, keyboard.hidden)
        assertEquals(listOf("back"), calls)
    }

    @Test
    fun selectOpensTheKeyboardAgainForBackToClose() {
        showField(ImeAction.Go)
        press(KeyEvent.KEYCODE_BACK)
        press(KeyEvent.KEYCODE_DPAD_CENTER)
        press(KeyEvent.KEYCODE_BACK)
        assertEquals(2, keyboard.hidden)
        assertEquals(emptyList(), calls)
    }
}
