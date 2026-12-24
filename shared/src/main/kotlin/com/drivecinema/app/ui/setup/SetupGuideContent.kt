package com.drivecinema.app.ui.setup

/**
 * In-app "Setup guide" text. Every [NamingExample] is checked against MediaFilenameParser in
 * SetupGuideContentTest, so the guide can never promise a file name the app doesn't understand.
 */
sealed interface NamingExample {
    val fileName: String

    data class Movie(override val fileName: String, val title: String, val year: Int?) : NamingExample
    data class Episode(override val fileName: String, val season: Int, val episode: Int) : NamingExample
}

/** What DriveCinema shows for the example's file: "Inception (2010)", "Season 4, episode 7". */
val NamingExample.shownAs: String
    get() = when (this) {
        is NamingExample.Movie -> if (year != null) "$title ($year)" else title
        is NamingExample.Episode -> "Season $season, episode $episode"
    }

/** Where a guide section is shown (Task J.7): some features exist only on some platforms. */
enum class GuidePlatform { PHONE, TV, DESKTOP }

/** The Help Center's groups (Task P.4), in the order they are shown. */
enum class GuideCategory(val label: String) {
    GET_STARTED("Get started"),
    WATCHING("Watching"),
    DEVICES("Devices"),
    SHARING("Sharing and privacy"),
    PROBLEMS("Problems")
}

/** An icon in a [GuideIllustration.Flow]; each platform draws it with its own icon set. */
enum class GuideIcon { PHONE, TV, PC, WIFI, VPN, CLOUD, FOLDER, LOCK }

/** One stop of a [GuideIllustration.Flow]: an icon and a short label under it. */
data class GuideFlowNode(val icon: GuideIcon, val label: String)

/** A topic's picture (Task P.4), drawn by each platform from this data; there are no image files. */
sealed interface GuideIllustration {
    /** [SetupGuideContent.FOLDER_TREE] with folder and file icons. */
    data object Folders : GuideIllustration

    /** The topic's [GuideSection.examples]: file name → what DriveCinema shows. */
    data object FileNames : GuideIllustration

    /** Devices or places, left to right, with an arrow between each two. */
    data class Flow(val nodes: List<GuideFlowNode>, val caption: String? = null) : GuideIllustration
}

/**
 * One Help Center topic (a "section" of the J.7 guide). [steps] are done in order and numbered; [tips] are the rest
 * ("Good to know").
 */
data class GuideSection(
    val id: String,
    val category: GuideCategory,
    val title: String,
    val intro: String? = null,
    val steps: List<String> = emptyList(),
    val tips: List<String> = emptyList(),
    val illustration: GuideIllustration? = null,
    val examples: List<NamingExample> = emptyList(),
    val platforms: Set<GuidePlatform> = GuidePlatform.entries.toSet()
) {
    /** The topics on names end with a way to the naming helper. */
    val offersNamingHelper: Boolean get() = category == GuideCategory.GET_STARTED

    /** Every sentence of the topic, in reading order. */
    val text: List<String> get() = listOfNotNull(intro) + steps + tips
}

/** One line of [SetupGuideContent.FOLDER_TREE]: its depth (0 for the library folder), its name and whether it's a folder. */
data class FolderTreeLine(val depth: Int, val name: String, val isFolder: Boolean)

object SetupGuideContent {

    val FOLDER_TREE = """
        Streaming/
        ├── Films/
        │   └── The Lego Movie (2014).mkv
        └── Series/
            └── Breaking Bad (2008)/
                └── Season 01/
                    └── Breaking Bad S01E01.mkv
    """.trimIndent()

    /** [FOLDER_TREE] as lines to draw with icons: every 4 characters of "│   " or "├── " are one level. */
    val folderTreeLines: List<FolderTreeLine> = FOLDER_TREE.lines().map { line ->
        val name = line.trimStart('│', '├', '└', '─', ' ')
        FolderTreeLine(depth = (line.length - name.length) / 4, name = name.removeSuffix("/"), isFolder = name.endsWith("/"))
    }

    // Topic ids: other screens link to some of them (the folder picker to FOLDERS, Settings to ABOUT).
    const val FOLDERS = "folders"
    const val FILM_NAMES = "film-names"
    const val EPISODE_NAMES = "episode-names"
    const val FORMATS = "formats"
    const val SKIP_INTRO = "skip-intro"
    const val LISTS = "lists"
    const val COLLECTIONS = "collections"
    const val TV_SIGN_IN = "tv-sign-in"
    const val DEVICE_FOLDERS = "device-folders"
    const val COMPUTER_FOLDERS = "computer-folders"
    const val PC_STREAMING = "pc-streaming"
    const val IMPORT = "import"
    const val SHARE = "share"
    const val PAIRED_ACCESS = "paired-access"
    const val ABOUT = "about"
    const val PROBLEMS = "problems"

    private val PHONE_AND_TV = setOf(GuidePlatform.PHONE, GuidePlatform.TV)
    private val DESKTOP_ONLY = setOf(GuidePlatform.DESKTOP)

    /** Every topic, in Help Center order (by [GuideCategory]); [sectionsFor] picks one platform's. */
    val sections: List<GuideSection> = listOf(
        GuideSection(
            id = FOLDERS,
            category = GuideCategory.GET_STARTED,
            title = "Set up your folders",
            intro = "DriveCinema reads one library folder in Google Drive. Inside it, put a Films folder and a Series folder.",
            illustration = GuideIllustration.Folders,
            steps = listOf(
                "Create a folder in Google Drive, for example \"Streaming\".",
                "Inside it, create \"Films\" and \"Series\" (capital letters don't matter).",
                "Put each film in Films. Give each series its own folder, with season folders inside.",
                "In DriveCinema, choose that folder as your library. One named \"Streaming\" is found by itself when you sign in."
            ),
            tips = listOf(
                "The year helps when two films or two series share a title.",
                "Films may also sit in folders of their own inside Films. Named \"Title (Year)\", such a folder names the film in it, whatever the file is called. Season folders are called \"Season 1\", \"Season 01\" or \"S1\".",
                "Episodes may sit directly in the show folder too, but then name them \"Show - S02E05.mkv\", with the show name; otherwise they count as season 1.",
                "Videos placed directly in the library folder are treated as films."
            )
        ),
        GuideSection(
            id = FILM_NAMES,
            category = GuideCategory.GET_STARTED,
            title = "Name your films",
            intro = "Best format:  Title (Year).mkv  — the year is what makes posters and details match.",
            illustration = GuideIllustration.FileNames,
            tips = listOf(
                "Or put the film in a folder named \"Title (Year)\", one film in each: then the file can keep any name.",
                "Dots, underscores and dashes are fine; they become spaces.",
                "Anything after the year (1080p, BluRay, x264…) is ignored.",
                "Without a year, extra tags stay in the title and the poster may not be found."
            ),
            examples = listOf(
                NamingExample.Movie("Dune Part Two (2024).mkv", "Dune Part Two", 2024),
                NamingExample.Movie("Inception.2010.1080p.BluRay.x264.mkv", "Inception", 2010),
                NamingExample.Movie("The.Matrix.[1999].mkv", "The Matrix", 1999)
            )
        ),
        GuideSection(
            id = EPISODE_NAMES,
            category = GuideCategory.GET_STARTED,
            title = "Name your episodes",
            intro = "Best format:  Show - S01E01 - Episode title.mkv",
            illustration = GuideIllustration.FileNames,
            tips = listOf(
                "The episode number comes from the file name. S01E05 is the safest, but in a series folder nearly any way to write it works: 05, E05, Ep 5, 1x05, 1e05, S105.",
                "For files inside a season folder, the season number comes from the folder name.",
                "The show name comes from the show's folder, so the name in the file is optional.",
                "Files without an episode number are all treated as episode 1, so they would overlap.",
                "A series page's ${SettingsLabels.NAMING_CHECK} shows what the app makes of each of its files."
            ),
            examples = listOf(
                NamingExample.Episode("Breaking Bad - S01E01 - Pilot.mkv", season = 1, episode = 1),
                NamingExample.Episode("Stranger.Things.S04E07.mkv", season = 4, episode = 7),
                NamingExample.Episode("S02E05 - Episode Name.mp4", season = 2, episode = 5)
            )
        ),
        GuideSection(
            id = FORMATS,
            category = GuideCategory.WATCHING,
            title = "Video, audio and subtitles",
            intro = "MP4 or MKV with H.264 or H.265 (HEVC) video plays on phones, TVs and computers.",
            tips = listOf(
                "File types found: .mp4 and .mkv (recommended), also .avi, .mov, .wmv, .m4v, .webm, .ts.",
                "Video: H.264 plays everywhere. H.265 (HEVC) gives smaller files and plays on modern phones and TVs.",
                "Audio: AAC, MP3, Opus, FLAC, Dolby Digital (AC-3, E-AC-3), DTS and TrueHD all play with sound. When a phone or TV can't decode Dolby or DTS itself, DriveCinema decodes it; the desktop plays them with VLC.",
                "A film with several audio tracks (languages, commentary): pick one with the Audio button in the player.",
                "Subtitles inside the video (common in MKV files): pick them with the Subtitles button in the player, or turn them off. Subtitles in separate .srt files next to a video on Drive aren't shown yet."
            )
        ),
        GuideSection(
            id = SKIP_INTRO,
            category = GuideCategory.WATCHING,
            title = "Skip intro",
            tips = listOf(
                "When an episode's intro times are known, a \"Skip intro\" button appears while the intro plays. On the TV, press OK to skip (Back hides the button); on the desktop, press S.",
                "When another episode follows, a \"Next episode\" button appears as the credits start, or in the last 45 seconds when their time isn't known. It never moves on by itself. On the TV, press OK to go on or Back to hide it; on the desktop, press N.",
                "The times come from SkipDB (skipdb.tv), or from IntroDB (introdb.app) when SkipDB has none. DriveCinema sends them the show, season and episode number, plus the video's length to SkipDB, and nothing else: no file names, no account, no watch history.",
                "The button only appears when the times were made for a video of the same length as yours, so it never skips to the wrong place. Many episodes have no times yet.",
                "Turn it off in ${SettingsLabels.path(SettingsLabels.SKIP_INTRO)}. Then nothing is sent, and \"Next episode\" only appears in the last 45 seconds."
            )
        ),
        GuideSection(
            id = LISTS,
            category = GuideCategory.WATCHING,
            title = "Watchlist and your own lists",
            tips = listOf(
                "Open a film or series and choose Add to list (the bookmark button) to put it on the Watchlist or on a list of your own. The same menu makes a new list.",
                "Your lists are under My Lists on the TV and the desktop, and in Library → Lists on the phone. The Watchlist is on Home too.",
                "Deleting a list never deletes a film. The Watchlist can't be renamed or deleted.",
                "With \"${SettingsLabels.SYNC_WITH_MY_DEVICES}\" on, your lists are the same on all your devices.",
                "A title whose source is not connected is hidden from the list, and comes back with it."
            )
        ),
        GuideSection(
            id = COLLECTIONS,
            category = GuideCategory.WATCHING,
            title = "Film collections",
            tips = listOf(
                "Films that belong together, such as the parts of a series of films, are one stacked card in Films. Open it to see them in release order and to play the next one.",
                "To see every film on its own, turn off Group collections: in the Show menu on the TV, with the button beside the sort on the phone, and above the films on the desktop.",
                "Collections come from TMDB, so a film without a match there is not in one. You need at least two films of a collection."
            )
        ),
        GuideSection(
            id = TV_SIGN_IN,
            category = GuideCategory.DEVICES,
            title = "Sign in on a TV",
            intro = "TVs can't use Google sign-in, so a TV signs in through your phone. The phone must be signed in and on the same Wi-Fi.",
            illustration = GuideIllustration.Flow(
                listOf(
                    GuideFlowNode(GuideIcon.TV, "TV shows a code"),
                    GuideFlowNode(GuideIcon.PHONE, "Phone: enter the code"),
                    GuideFlowNode(GuideIcon.LOCK, "Sign-in sent, encrypted")
                ),
                caption = "Both on the same Wi-Fi"
            ),
            steps = listOf(
                "On the TV: open DriveCinema. It shows a 6-character code and its address.",
                "On the phone: ${SettingsLabels.path(SettingsLabels.PAIR_A_TV)} → enter the code. The phone finds the TV on the Wi-Fi; if it doesn't, type the TV's address shown on the TV."
            ),
            tips = listOf(
                "After 3 wrong codes the TV stops listening: choose New code on the TV.",
                "The phone hands its sign-in to the TV, encrypted. The TV then shows the same library as the phone and keeps it after a restart (see \"What paired devices can access\")."
            )
        ),
        GuideSection(
            id = DEVICE_FOLDERS,
            category = GuideCategory.DEVICES,
            title = "Videos stored on this device",
            platforms = PHONE_AND_TV,
            steps = listOf(
                "${SettingsLabels.path(SettingsLabels.LOCAL_FOLDERS, SettingsLabels.ADD_FOLDER)}, then pick a folder on the phone (or a USB drive on a TV that supports it).",
                "Use the same layout and names as on Drive: Films and Series folders inside the folder you pick."
            ),
            tips = listOf(
                "If the same film or episode is on Drive and on the device, it appears once and plays the local copy — no internet needed. Watch progress carries over between both copies.",
                "When DriveCinema isn't sure two titles are the same (for example a file without a year), it adds it separately and asks you: ${SettingsLabels.path(SettingsLabels.REVIEW_DUPLICATES)}.",
                "Removing a folder hides its videos; your watch history is kept."
            )
        ),
        GuideSection(
            id = COMPUTER_FOLDERS,
            category = GuideCategory.DEVICES,
            title = "Videos stored on this computer",
            platforms = DESKTOP_ONLY,
            steps = listOf(
                "In Settings, open Folders → Add folder, then pick a folder on this computer or on an external drive.",
                "DriveCinema reads what is in it: Films, Series, or Films and series. If it reads it wrong, choose the right one from the folder's ⋯ menu."
            ),
            tips = listOf(
                "Downloads with long release names are recognised, and show under their real titles. The files themselves are never renamed or moved.",
                "New videos appear by themselves within a few minutes. Samples and Blu-ray disc folders can't be used: click \"left out\" on the folder to see them.",
                "If the same film or episode is on Drive and on this computer, it appears once and plays the local copy — no internet needed. Watch progress carries over between both copies.",
                "Removing a folder hides its videos; your watch history is kept."
            )
        ),
        GuideSection(
            id = PC_STREAMING,
            category = GuideCategory.DEVICES,
            title = "Stream from your PC",
            intro = "Watch the films in a computer's folders on your phone, TV or another computer, without uploading them to Drive.",
            illustration = GuideIllustration.Flow(
                listOf(
                    GuideFlowNode(GuideIcon.PC, "PC shares its folders"),
                    GuideFlowNode(GuideIcon.WIFI, "Home network"),
                    GuideFlowNode(GuideIcon.TV, "Phone, TV or computer")
                ),
                caption = "Away from home: through Tailscale"
            ),
            steps = listOf(
                "The PC must be switched on, with DriveCinema open, and on the same home network as the phone or TV.",
                "On the PC, in Settings: open Folders, add your folders, and switch on Stream for each one your devices may play.",
                "Windows asks once \"Allow DriveCinema to communicate on these networks?\": allow Private networks only. On public networks (cafés, hotels) sharing stays blocked.",
                "Pair each device once. On the PC, under Folders → My devices, Pair shows a 6-character code. On the phone or TV: ${SettingsLabels.path(SettingsLabels.MY_PCS, SettingsLabels.ADD_A_PC)} → ${SettingsLabels.SEARCH_THIS_NETWORK} → enter the code → ${SettingsLabels.PAIR}. On another computer: Play from another PC, in Settings."
            ),
            tips = listOf(
                "The PC's films and series appear in your library. A title that is also on Drive stays one title: at home it plays from the PC, and from Drive when the PC is off.",
                "If the connection to the PC is too slow for a film, DriveCinema asks: Play from Drive (when the film is also on Drive) or Play from the PC anyway.",
                "Away from home: install Tailscale (a free VPN) on the PC and on the phone, signed in to the same Tailscale account. On the PC, under Folders → My devices, switch on Away from home, with Tailscale and note the address it shows; on the phone enter it in ${SettingsLabels.path(SettingsLabels.MY_PCS)}: under ${SettingsLabels.AWAY_FROM_HOME} when adding the PC, or later with ${SettingsLabels.SET_TAILSCALE_ADDRESS} on the PC's card.",
                "The PC isn't found: check that both are on the same Wi-Fi, not a guest network. Some routers keep devices from seeing each other (\"AP isolation\" or \"client isolation\"): turn it off in the router settings, or type the PC's address by hand (the PC shows it under the pairing code).",
                "A PC on another part of the network (another subnet, e.g. behind a second router) isn't found by Search this network: type its address by hand.",
                "The PC's titles disappeared: DriveCinema is closed on the PC, or the PC is asleep. They come back after a Refresh once the PC is on again."
            )
        ),
        GuideSection(
            id = IMPORT,
            category = GuideCategory.DEVICES,
            title = "Upload to Drive",
            platforms = DESKTOP_ONLY,
            intro = "The desktop app can upload new videos from folders on this computer into your Drive library, so your phone and TV get them too.",
            illustration = GuideIllustration.Flow(
                listOf(
                    GuideFlowNode(GuideIcon.FOLDER, "Folder on this computer"),
                    GuideFlowNode(GuideIcon.CLOUD, "Drive: Films and Series"),
                    GuideFlowNode(GuideIcon.TV, "Phone and TV")
                ),
                caption = "Only new videos; nothing is moved or deleted"
            ),
            steps = listOf(
                "In Settings, open Folders and switch on Upload to Drive for a folder. The first time, choose Allow uploads to Drive: Google asks for full access to your Drive: DriveCinema needs it to put files into your existing Films and Series folders. Phones and TVs keep read-only access.",
                "If the folder already has videos, choose whether only new ones are uploaded or all of them. A new video is uploaded once it has finished copying or downloading: films to Films/, episodes to Series/<Show>/Season NN/ (the show and season folders are made when missing)."
            ),
            tips = listOf(
                "A download gets its library name on Drive by itself when DriveCinema is sure what it is. If not, a white bar on top of the Folders page asks: choose Answer, then click the right poster, find it with Choose…, or keep the file off Drive with Don't upload. Undo takes the last answer back.",
                "Files DriveCinema can't place (no SxxEyy, an Extras folder) show \"Needs review\" under Uploading and are not uploaded.",
                "Uploading never moves, renames or deletes your local files, and changes nothing already on Drive. Only the Naming helper and Naming check rename files, after you confirm the new names.",
                "When a drive isn't connected, its uploads wait and go on once it is back.",
                "Remove write access (Settings → Library & playback) signs you out; sign in again for the normal read-only access."
            )
        ),
        GuideSection(
            id = SHARE,
            category = GuideCategory.SHARING,
            title = "Share your library with someone",
            steps = listOf(
                "In Google Drive, right-click your library folder → Share → add the other person's Google account. \"Viewer\" is enough.",
                "They sign in to DriveCinema with that account; your folder appears under \"Shared with you\", next to the folders in their own Drive."
            ),
            tips = listOf(
                "Anyone can switch between libraries later: ${SettingsLabels.path(SettingsLabels.SWITCH_LIBRARY_FOLDER)} on the phone and TV, Change folder in Settings on the desktop.",
                "People only ever see folders that were shared with their account — nothing else from your Drive."
            )
        ),
        GuideSection(
            id = PAIRED_ACCESS,
            category = GuideCategory.SHARING,
            title = "What paired devices can access",
            tips = listOf(
                "A TV paired with your phone gets your phone's Google sign-in: it can read the same Drive library, read-only, like the phone. Signing out on the phone doesn't sign out the TV: sign out on the TV too, or remove DriveCinema's access at myaccount.google.com/permissions (that signs out every device).",
                "A device paired with your PC can only list and play the videos in the folders you stream — nothing else on the PC — and it gets no Google sign-in. Each device has its own key; remove one on the PC: Folders → My devices → click the device.",
                "Other devices on your network can't connect: they would need a pairing code, and the PC's stream is encrypted. After 3 wrong codes, pairing stops until you start it again.",
                "With Away from home off, only devices on your home network can reach the PC. While no folder has Stream on, the PC doesn't listen at all."
            )
        ),
        GuideSection(
            id = ABOUT,
            category = GuideCategory.SHARING,
            title = "About & credits",
            intro = TMDB_NOTICE,
            tips = listOf(
                "Posters, backdrops and descriptions come from TMDB (The Movie Database, themoviedb.org).",
                SkipIntroTexts.ATTRIBUTION,
                "Your videos stay in your own Google Drive. DriveCinema only reads them; only the desktop app can upload new videos, and rename or move files when you confirm it. It never deletes anything there.",
                "The desktop app plays videos with VLC (libVLC) through vlcj.",
                "DriveCinema is free software under the GNU GPL v3."
            )
        ),
        GuideSection(
            id = PROBLEMS,
            category = GuideCategory.PROBLEMS,
            title = "If something doesn't work",
            tips = listOf(
                "\"Folder must contain Films, Series…\": rename the folders inside your library to Films and Series, then tap Refresh.",
                "A film plays without sound: try another track with the Audio button in the player. If no track has sound, please report your device model and the audio format shown on the film's details page.",
                "Wrong or missing poster: rename the file to Title (Year).mkv; details are updated on the next sync.",
                "A shared folder is missing: check it was shared with exactly the Google account you signed in with, then tap Refresh.",
                "The PC's films don't appear: see \"Stream from your PC\"."
            )
        )
    )

    /** The topics [platform] shows, in Help Center order (Task J.7's per-platform choice). */
    fun sectionsFor(platform: GuidePlatform): List<GuideSection> = sections.filter { platform in it.platforms }

    /** [platform]'s topics in their groups, in [GuideCategory] order; empty groups are left out. */
    fun categoriesFor(platform: GuidePlatform): List<Pair<GuideCategory, List<GuideSection>>> =
        sectionsFor(platform).groupBy { it.category }.toList().sortedBy { it.first.ordinal }

    /** The topic with [id] if [platform] shows it. */
    fun topic(platform: GuidePlatform, id: String): GuideSection? = sectionsFor(platform).find { it.id == id }

    /** [platform]'s topics with [query] in their title or text, ignoring case; a blank query keeps them all. */
    fun search(platform: GuidePlatform, query: String): List<Pair<GuideCategory, List<GuideSection>>> {
        val needle = query.trim()
        return categoriesFor(platform)
            .map { (category, topics) ->
                category to topics.filter { topic -> topic.title.contains(needle, ignoreCase = true) || topic.text.any { it.contains(needle, ignoreCase = true) } }
            }
            .filter { it.second.isNotEmpty() }
    }

    /**
     * A "Problems" tip as a heading and its fix, split at the first ": " ("Wrong or missing poster" / "rename the
     * file…"). Null when the tip has no such colon.
     */
    fun problemAndFix(tip: String): Pair<String, String>? {
        val at = tip.indexOf(": ")
        if (at <= 0) return null
        return tip.substring(0, at) to tip.substring(at + 2).replaceFirstChar { it.uppercase() }
    }

    const val INTRO = "Short answers, with the exact names to use."
    const val SEARCH = "Search help"
    const val LOOKS_LIKE_THIS = "It should look like this"
    const val FILE_NAMES = "What DriveCinema makes of a file name"
    const val STEPS = "Steps"
    const val GOOD_TO_KNOW = "Good to know"
    const val NOT_SURE = "Not sure about a name? The Naming helper gives you one to copy."
    const val TV_NOT_SURE = "Not sure about a name? Open Naming helper in Settings."
    const val OPEN_NAMING_HELPER = "Open Naming helper"

    fun nothingFound(query: String): String = "Nothing in the Help Center about \"${query.trim()}\"."

    /** Required wording from TMDB's API terms (Milestone J.3). */
    const val TMDB_NOTICE = "This product uses the TMDB API but is not endorsed or certified by TMDB."
}
