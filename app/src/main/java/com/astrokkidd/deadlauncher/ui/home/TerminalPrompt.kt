package com.astrokkidd.deadlauncher.ui.home

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.astrokkidd.deadlauncher.LauncherApp
import com.astrokkidd.deadlauncher.data.AppInfo
import com.astrokkidd.deadlauncher.data.Contact
import com.astrokkidd.deadlauncher.data.Contacts
import kotlinx.coroutines.launch
import com.astrokkidd.deadlauncher.security.AppLauncher
import com.astrokkidd.deadlauncher.ui.components.BlinkCursor
import com.astrokkidd.deadlauncher.ui.components.TText
import com.astrokkidd.deadlauncher.ui.components.termStyle
import com.astrokkidd.deadlauncher.ui.theme.LocalTerminal
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Pages the terminal can switch to. */
object Pages {
    const val HOME = 0
    const val APPS = 1
    const val SYS = 2
}

private enum class Kind { COMMAND, OUT, ERR }

private data class Line(val text: String, val kind: Kind)

/** Scrollback survives the HOME page being disposed while you're on another screen. */
private object Session {
    val lines = mutableStateListOf<Line>()
    fun print(text: String, kind: Kind = Kind.OUT) {
        text.lines().forEach { lines += Line(it, kind) }
        while (lines.size > 60) lines.removeAt(0)
    }
}

private val HELP = """
    COMMANDS
      ./<app>    run an app
      call <who> phone a contact or number (./call)
      ls         app list
      sys        settings
      fav        list favorites
      date       date and time
      whoami     current user
      echo <x>   print text
      clear      clear screen
      --help     this list (--h)
""".trimIndent()

/** App labels in command form: lowercase, spaces as underscores. */
private fun commandName(label: String) = label.lowercase(Locale.getDefault()).trim().replace(Regex("\\s+"), "_")

/** Lowercase letters and digits only, so `./google_maps`, `./googlemaps` and `./Google Maps` all match. */
private fun norm(s: String) = s.lowercase(Locale.getDefault()).filter { it.isLetterOrDigit() }

/** Best matches for [query]: an exact name wins, then names starting with it, then names containing it. */
private fun matchApps(apps: List<AppInfo>, query: String): List<AppInfo> {
    val q = norm(query)
    if (q.isEmpty()) return emptyList()
    val exact = apps.filter { norm(it.label) == q }
    if (exact.isNotEmpty()) return exact
    val prefix = apps.filter { norm(it.label).startsWith(q) }
    if (prefix.isNotEmpty()) return prefix
    return apps.filter { norm(it.label).contains(q) }
}

/** For `call <who>` and `./call <who>`: what follows the command (maybe empty), or null for other commands. */
private fun callQuery(line: String): String? {
    val l = line.trimStart()
    val lower = l.lowercase(Locale.ROOT)
    for (p in listOf("./call", "call")) {
        if (lower == p) return ""
        if (lower.startsWith("$p ")) return l.drop(p.length).trim()
    }
    return null
}

/**
 * The HOME prompt: a small shell. Runs apps with `./name`, switches screens with `ls` and
 * `sys`, and explains itself with `--help`.
 */
@Composable
fun TerminalPrompt(username: String, scroll: ScrollState, onNavigate: (Int) -> Unit) {
    val app = LauncherApp.instance
    val context = LocalContext.current
    val t = LocalTerminal.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val allApps by app.apps.apps.collectAsStateWithLifecycle()
    val security by app.security.state.collectAsStateWithLifecycle()
    val settings by app.settings.state.collectAsStateWithLifecycle()
    var input by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }
    val prompt = "$username@dead:~$ "

    val apps = remember(allApps, security.hidden) {
        allApps.filter { it.packageName !in security.hidden }.distinctBy { it.packageName }
    }
    val scope = rememberCoroutineScope()

    // ---- call <who> ----
    var contacts by remember { mutableStateOf<List<Contact>?>(null) }
    var pendingCall by remember { mutableStateOf<String?>(null) }
    var permissionReplies by remember { mutableIntStateOf(0) }
    var askedPermission by remember { mutableStateOf(false) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionReplies++
    }
    val callInput = callQuery(input)
    LaunchedEffect(callInput != null) {
        if (callInput != null && contacts == null && Contacts.canRead(context)) contacts = Contacts.all(context)
    }
    val contactSuggestions = remember(callInput, contacts) {
        if (callInput.isNullOrBlank() || Contacts.isNumber(callInput)) emptyList()
        else Contacts.match(contacts.orEmpty(), callInput).take(5)
    }

    val suggestions = remember(input, apps) {
        if (callInput == null && input.startsWith("./") && input.length > 2) matchApps(apps, input.drop(2)).take(5) else emptyList()
    }

    // Keep the prompt in view while typing (the keyboard shrinks the screen).
    LaunchedEffect(focused, scroll.maxValue, Session.lines.size, suggestions.size) {
        if (focused) scroll.animateScrollTo(scroll.maxValue)
    }

    fun leave(page: Int) {
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        onNavigate(page)
    }

    fun launch(a: AppInfo) {
        Session.print("exec ${commandName(a.label)}")
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        AppLauncher.launch(context, a)
    }

    fun dial(name: String, number: String) {
        Session.print("dialing $name  $number")
        if (!Contacts.canCall(context)) Session.print("(no call permission: opening the dialer)")
        focusManager.clearFocus(force = true)
        keyboard?.hide()
        Contacts.call(context, number)
    }

    fun call(query: String) {
        if (query.isEmpty()) {
            Session.print("usage: call <name or number>   e.g. call mom", Kind.ERR)
            return
        }
        // Ask once for both permissions; after that, work with whatever was granted.
        val missing = listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE).filter {
            !(if (it == Manifest.permission.READ_CONTACTS) Contacts.canRead(context) else Contacts.canCall(context))
        }
        if (missing.isNotEmpty() && !askedPermission) {
            askedPermission = true
            pendingCall = query
            Session.print("requesting contacts and phone access...")
            permissions.launch(missing.toTypedArray())
            return
        }
        if (Contacts.isNumber(query)) {
            dial(query, query)
            return
        }
        if (!Contacts.canRead(context)) {
            Session.print("call: no access to contacts. grant it in app info, or call a number.", Kind.ERR)
            return
        }
        scope.launch {
            val list = Contacts.all(context).also { contacts = it }
            val found = Contacts.match(list, query)
            when {
                found.isEmpty() -> Session.print("call: no such contact: $query", Kind.ERR)
                found.size == 1 -> found.first().let { dial(it.name, it.best.number) }
                else -> {
                    Session.print("call: $query: ambiguous. did you mean:", Kind.ERR)
                    found.take(8).forEach { Session.print("  call ${commandName(it.name)}") }
                }
            }
        }
    }

    // Retry the call that was waiting on the permission prompt.
    LaunchedEffect(permissionReplies) {
        pendingCall?.let { q ->
            pendingCall = null
            call(q)
        }
    }

    fun run(raw: String) {
        val line = raw.trim()
        input = ""
        if (line.isEmpty()) return
        Session.print(prompt + line, Kind.COMMAND)
        val cmd = line.substringBefore(' ').lowercase(Locale.ROOT)
        val arg = line.substringAfter(' ', "").trim()
        when {
            callQuery(line) != null -> call(callQuery(line)!!)
            line.startsWith("./") -> {
                val name = line.drop(2).trim()
                val found = matchApps(apps, name)
                when {
                    name.isEmpty() -> Session.print("usage: ./<app>   e.g. ./${apps.firstOrNull()?.let { commandName(it.label) } ?: "clock"}", Kind.ERR)
                    found.isEmpty() -> Session.print("./$name: no such app", Kind.ERR)
                    found.size == 1 -> launch(found.first())
                    else -> {
                        Session.print("./$name: ambiguous. did you mean:", Kind.ERR)
                        found.take(8).forEach { Session.print("  ./${commandName(it.label)}") }
                    }
                }
            }
            cmd in setOf("--help", "--h", "-h", "help", "man", "?") -> Session.print(HELP)
            cmd == "ls" -> leave(Pages.APPS)
            cmd in setOf("sys", "settings", "config") -> leave(Pages.SYS)
            cmd == "clear" || cmd == "cls" -> Session.lines.clear()
            cmd == "fav" -> {
                val favs = settings.favorites.mapNotNull { pkg -> apps.firstOrNull { it.packageName == pkg } }
                if (favs.isEmpty()) Session.print("no favorites. long-press an app in ls to add one.")
                favs.forEach { Session.print("  ./${commandName(it.label)}") }
            }

            cmd == "date" -> Session.print(
                ZonedDateTime.now().format(DateTimeFormatter.ofPattern("EEE dd MMM yyyy HH:mm:ss zzz", Locale.getDefault())),
            )
            cmd == "whoami" -> Session.print(username)
            cmd == "echo" -> Session.print(arg)
            cmd in setOf("exit", "logout") -> Session.print("there is no exit.", Kind.ERR)
            cmd == "sudo" -> Session.print("$username is not in the sudoers file. this incident will be reported.", Kind.ERR)
            else -> Session.print("dead: command not found: $cmd. try --help", Kind.ERR)
        }
    }

    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Session.lines.forEach { l ->
            TText(
                l.text,
                size = 18.sp,
                color = when (l.kind) {
                    Kind.COMMAND -> t.dim
                    Kind.OUT -> t.fg
                    Kind.ERR -> t.alert
                },
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .clickable {
                    runCatching { focusRequester.requestFocus() }
                    keyboard?.show()
                }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TText(prompt, size = 18.sp)
            Box(Modifier.weight(1f)) {
                BasicTextField(
                    value = input,
                    onValueChange = { input = it.replace("\n", "") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester)
                        .onFocusChanged { focused = it.isFocused },
                    singleLine = true,
                    textStyle = termStyle(t, t.fg, 18.sp),
                    cursorBrush = SolidColor(t.fg),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.None,
                        autoCorrectEnabled = false,
                        keyboardType = KeyboardType.Uri, // has '.', '/' and '-' on the first page
                        imeAction = ImeAction.Go,
                    ),
                    keyboardActions = KeyboardActions(onGo = { run(input) }, onDone = { run(input) }),
                )
                if (!focused && input.isEmpty()) BlinkCursor(18.sp)
            }
        }
        contactSuggestions.forEach { c ->
            TText(
                "  call ${commandName(c.name)}   ${c.best.number}",
                size = 18.sp,
                color = t.dim,
                maxLines = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        input = ""
                        Session.print(prompt + "call ${commandName(c.name)}", Kind.COMMAND)
                        dial(c.name, c.best.number)
                    }
                    .padding(vertical = 4.dp),
            )
        }
        suggestions.forEach { a ->
            TText(
                "  ./${commandName(a.label)}",
                size = 18.sp,
                color = t.dim,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { input = ""; Session.print(prompt + "./${commandName(a.label)}", Kind.COMMAND); launch(a) }
                    .padding(vertical = 4.dp),
            )
        }
        if (Session.lines.isEmpty() && !focused) {
            TText("type --help for commands", size = 16.sp, color = t.faint)
        }
    }

}

