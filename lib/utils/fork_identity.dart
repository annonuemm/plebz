import 'dart:io' show Platform;

import 'package:flutter/foundation.dart';
import 'package:flutter/services.dart';

import '../services/trackers/tracker_constants.dart';

/// What this fork calls itself on the About page and in its license entry.
/// The translations carry the same name (`t.app.title` and the texts that name
/// the app); what the app tells Plex and Jellyfin stays "Plezy" on purpose —
/// servers would otherwise take it for a new, unknown device.
const forkAppName = 'Plebz';

/// The Plezy release this build is merged up to. Plebz numbers its own versions
/// (pubspec), so this is where the base is named — About shows it, and
/// `scripts/publish_public.sh` puts it in every public commit. Set it at each
/// upstream merge.
const upstreamBaseVersion = '2.26.0';

/// Where Plebz publishes its releases, as "owner/repository" on GitHub.
/// Releases carry the arm32 and arm64 APKs `scripts/build_apk.sh` names; an
/// x86_64 device finds no file for itself and says so.
const plebzReleaseRepository = 'annonuemm/plebz';

/// How Plebz introduces itself to Wikimedia, which serves most of the Sport
/// tab's crests. Its servers throttle requests from a client that does not
/// name itself and a way to reach it: with the plain "Plezy" every other
/// image gets, a burst of crests came back as 429 for 39 of 44 clubs, this way
/// for a handful at most. The release repository is the public contact.
const wikimediaUserAgent = 'Plebz (https://github.com/$plebzReleaseRepository)';

/// Whether this build can update itself: Android only (the Mac build is
/// private), and only once there is a repository to ask.
bool get plebzUpdatesAvailable =>
    debugPlebzUpdatesAvailable ?? (Platform.isAndroid && plebzReleaseRepository.isNotEmpty);

@visibleForTesting
bool? debugPlebzUpdatesAvailable;

/// TMDB's required attribution, word for word, for apps that show its data.
const tmdbAttributionNotice = 'This product uses the TMDB API but is not endorsed or certified by TMDB.';

/// The log upload and Discord's poster go through `ice.plezy.app`, which
/// belongs to Plezy's developer. Watch Together runs on Open Watch Party relays
/// since Plezy 2.24 (`*.relay.openwatch.party`, its relay list from
/// `openwatch.party`), from the same developer's package; a room hands them the
/// viewer's name and which file on which server plays. This fork runs none of
/// its own, so the three stay switched off rather than send viewers' sessions,
/// logs and posters to someone else's server.
///
/// Getters rather than constants so the code they guard is not dead code.
bool get watchTogetherAvailable => debugPlezyHostedServicesAvailable;
bool get logUploadAvailable => debugPlezyHostedServicesAvailable;
bool get discordPosterUploadAvailable => debugPlezyHostedServicesAvailable;

/// Discord's rich presence, removed at the user's word (2026-10-02): the
/// settings don't offer it and the service never starts. A desktop feature to
/// begin with; the code stays for upstream merges.
bool get discordRichPresenceAvailable => debugDiscordRichPresenceAvailable;

/// Lets upstream's Discord tests keep running.
@visibleForTesting
bool debugDiscordRichPresenceAvailable = false;

/// Lets upstream's tests keep exercising the code behind those three switches.
@visibleForTesting
bool debugPlezyHostedServicesAvailable = false;

/// Plezy 2.25's "Show link" entries in a title's menu and the profile
/// switcher (a `plebz://` link with a QR code, for home automations): left out
/// at the user's word (2026-10-27), one more entry on every title for something
/// not used here. The links themselves work regardless.
bool get linkEntriesShown => debugLinkEntriesShown;

/// Lets upstream's tests keep exercising the link entries.
@visibleForTesting
bool debugLinkEntriesShown = false;

/// Plezy 2.26's question which copy to play when a Continue Watching row
/// merged several (the same title on Plex and Jellyfin, or in two libraries):
/// left out at the user's word (2026-11-09) — the row opens the copy it
/// shows, in one press, as before.
bool get continueWatchingCopyPickerShown => debugContinueWatchingCopyPickerShown;

/// Lets upstream's tests keep exercising the copy question.
@visibleForTesting
bool debugContinueWatchingCopyPickerShown = false;

/// Plezy 2.26's "Shuffle library" button over a library: taken out at the
/// user's word (2026-11-09), it made no sense to them. Shuffle of a show,
/// season, collection or playlist stays.
bool get libraryShuffleShown => debugLibraryShuffleShown;

/// Lets upstream's tests keep exercising the library shuffle.
@visibleForTesting
bool debugLibraryShuffleShown = false;

/// Plezy 2.26's "Genres" view of a library, a page of genre tiles that opens
/// Browse narrowed to one: left out at the user's word (2026-11-09) — Browse's
/// bar names the genre and switches it in one menu, so the extra page only
/// made it longer.
bool get genresTabShown => debugGenresTabShown;

/// Lets upstream's tests keep exercising the Genres view.
@visibleForTesting
bool debugGenresTabShown = false;

/// MyAnimeList and AniList sign in through the same host's OAuth proxy
/// (`ice.plezy.app/auth`), and MAL identifies itself with the app id Plezy
/// registered. This fork leaves them out: settings don't offer them, and a
/// session stored before is not loaded, so nothing talks to them on Plezy's
/// credentials — no scrobbling, no Explore or watchlist tab. The stored
/// session stays on disk untouched.
///
/// Trakt and MDBList went the same way on 2026-10-02 at the user's word: not
/// used, and Trakt's sign-in, like MDBList's, runs on the app ids Plezy
/// registered.
///
/// Simkl came back on 2026-10-06 at the user's word, as the tracker a profile
/// can keep its own progress in. It signs in with Simkl's device flow (AUTH
/// V2, since Plezy 2.23) straight at Simkl — no relay page on Plezy's host —
/// and still on the app id Plezy registered, which the user accepted; an own
/// id is `v2ClientId` in `simkl_constants.dart`.
const forkRemovedTrackers = {TrackerService.mal, TrackerService.anilist, TrackerService.trakt, TrackerService.mdblist};

bool isTrackerAvailable(TrackerService service) =>
    debugRemovedTrackersAvailable || !forkRemovedTrackers.contains(service);

/// Upstream's tracker tests exercise the shared session machinery through these
/// three services; they switch this on so that coverage keeps running.
@visibleForTesting
bool debugRemovedTrackersAvailable = false;

/// The app's own license — the repository's GPL-3.0 text, bundled as an asset
/// — listed under "Open-source licenses" beside the libraries', so a television
/// without a browser can still show it.
void registerForkLicense() {
  LicenseRegistry.addLicense(() async* {
    final text = await rootBundle.loadString('LICENSE');
    yield LicenseEntryWithLineBreaks(const [forkAppName], text);
  });
}
