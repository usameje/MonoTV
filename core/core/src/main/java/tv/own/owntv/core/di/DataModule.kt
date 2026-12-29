package tv.own.owntv.core.di

import kotlinx.coroutines.flow.map
import okhttp3.OkHttpClient
import okhttp3.Protocol
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.database.BulkInsertHelper
import tv.own.owntv.core.backup.UserDataResolver
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.download.DownloadEngine
import tv.own.owntv.core.download.DownloadManager
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.parser.M3uParser
import tv.own.owntv.core.parser.XtreamClient
import tv.own.owntv.core.launcher.LauncherIntegrationRepository
import tv.own.owntv.core.launcher.LauncherLaunchResolver
import tv.own.owntv.core.launcher.LauncherRecommendationPlanner
import tv.own.owntv.core.repository.EpgRepository
import tv.own.owntv.core.repository.SeriesRepository
import tv.own.owntv.core.repository.SourceRepository
import tv.own.owntv.core.tv.TvHomeRepository
import tv.own.owntv.core.tv.LiveLogoPosterArt
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.core.sync.SyncManager
import tv.own.owntv.core.sync.work.CatalogSyncScheduler
import tv.own.owntv.core.sync.work.EpgSyncScheduler
import tv.own.owntv.core.weather.WeatherRepository
import java.util.concurrent.TimeUnit

/** Networking, parsers, sync engine, and repositories. */
val dataModule = module {
    // Live snapshot of the global proxy. Backs OkHttp's ProxySelector/Authenticator AND mpv's http-proxy,
    // so the proxy can be toggled at runtime without rebuilding the singleton OkHttpClient below.
    single { tv.own.owntv.core.network.ProxyConfigHolder(get<tv.own.owntv.core.settings.SettingsRepository>().proxyConfig) }
    // Live snapshot of the global custom DNS (plain UDP or DoH). Same pattern as proxy — reads the
    // live DataStore snapshot so DNS can be toggled without rebuilding the OkHttpClient singleton.
    single { tv.own.owntv.core.network.DnsConfigHolder(get<tv.own.owntv.core.settings.SettingsRepository>().dnsConfig) }
    single {
        val proxyHolder = get<tv.own.owntv.core.network.ProxyConfigHolder>()
        val dnsHolder = get<tv.own.owntv.core.network.DnsConfigHolder>()
        val trust = tv.own.owntv.core.network.ExtraTrustAnchors(
            androidContext().resources.openRawResource(tv.own.owntv.core.R.raw.isrg_extra_roots),
        )
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)  // fast fail on dead host
            .readTimeout(20, TimeUnit.SECONDS)    // detect mid-sync disconnect quickly
            .writeTimeout(20, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)       // let SyncManager handle retries, not OkHttp
            // Global proxy (Approach 1): a ProxySelector/Authenticator that read the live snapshot, so
            // enabling/disabling the proxy takes effect immediately. Proxy off = DIRECT = exact prior
            // behavior. Credentials are never logged.
            .proxySelector(proxyHolder.proxySelector)
            .proxyAuthenticator(proxyHolder.proxyAuthenticator)
            // Global custom DNS: a Dns that reads the live snapshot so the DNS server can be changed
            // at runtime without rebuilding this singleton client. Off = system DNS = exact prior behavior.
            .dns(dnsHolder.dns)
            // Platform trust plus the Let's Encrypt roots older/current devices lack. Clients
            // derived with newBuilder() (streaming, players) inherit it.
            .sslSocketFactory(trust.sslSocketFactory, trust.trustManager)
            // Force HTTP/1.1. Several IPTV panels / EPG hosts (and their CDNs) have flaky HTTP/2 stacks
            // that send RST_STREAM(PROTOCOL_ERROR) on large/slow responses — e.g. big EPG XML downloads
            // which OkHttp surfaces as "stream was reset: PROTOCOL_ERROR". HTTP/1.1 sidesteps it
            // with no real downside for our mostly-single-stream downloads.
            .protocols(listOf(Protocol.HTTP_1_1))
            // Default a player-style UA for any request that didn't set one (e.g. Coil image loads),
            // since some IPTV panels reject the stock OkHttp UA. Per-source UAs still override this.
            .addInterceptor { chain ->
                val req = chain.request()
                val out = if (req.header("User-Agent").isNullOrBlank()) {
                    req.newBuilder().header("User-Agent", HttpClient.DEFAULT_USER_AGENT).build()
                } else {
                    req
                }
                chain.proceed(out)
            }
            .build()
    }
    // The playback engines' client: same proxy/DNS/UA/protocol configuration as the singleton above,
    // but its own connection pool, so a live stop can evict *stream* sockets without dropping keep-alive
    // for EPG, panel API, metadata and image traffic.
    single { tv.own.owntv.core.network.StreamingHttpClient(get()) }
    // Live timeshift buffers download on the streaming client, as the players would.
    single {
        tv.own.owntv.core.timeshift.TimeshiftManager(
            androidContext(),
            get<tv.own.owntv.core.network.StreamingHttpClient>().client,
        )
    }
    single { HttpClient(get()) }
    single { ConnectivityObserver(androidContext()) }
    // Category locks: the in-memory unlocks of this session, and the view that applies them (settings,
    // session, categoryDao).
    single { tv.own.owntv.core.customize.CategoryUnlockSession() }
    single { tv.own.owntv.core.categorylock.MenuChangeGuard(get(), get(), kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)) }
    single { tv.own.owntv.core.customize.CategoryLockView(get(), get(), get()) }
    // One count of wrong PINs per lock (profile, category, Settings) for the whole app, so moving to
    // another category or section does not start a fresh run of guesses, and guessing at one lock never
    // makes another wait. Monotonic clock: changing the time cannot end a wait.
    single { tv.own.owntv.core.categorylock.PinAttemptLimiters(android.os.SystemClock::elapsedRealtime) }
    // Which locked category a downloaded or recorded file the player is on belongs to, for the relock.
    single { tv.own.owntv.core.categorylock.PlayingFileCategory() }
    single { CustomizationStore(androidContext(), get()) }
    // The one check before anything plays, previews, records, downloads or opens (see PlaybackGate).
    single { tv.own.owntv.core.live.ChannelHeadingIndex(get(), get(), get(), get()) }
    single { tv.own.owntv.core.categorylock.FileCategories(get(), get(), get(), get(), get(), get<tv.own.owntv.core.download.DownloadServer>()) }
    single { tv.own.owntv.core.categorylock.PlaybackGate(tv.own.owntv.core.categorylock.StoredPlaybackGateRules(get(), get(), get(), get())) }
    single { tv.own.owntv.core.customize.LockedNotificationTitles(get(), get(), get(), get(), get(), get()) }
    single { tv.own.owntv.core.epg.EpgSourceStore(androidContext()) }
    single { tv.own.owntv.core.player.ForceMpvStore(androidContext(), get()) }
    // Per-channel "watched without a picture" memory, for the mobile audio-only mode.
    single { tv.own.owntv.core.player.AudioOnlyStore(androidContext(), get()) }
    // Per-item zoom/volume the player remembers (playbackPrefsDao, settings).
    single { tv.own.owntv.core.player.PlaybackPrefsStore(dao = get(), settings = get(), quirks = get()) }
    single { tv.own.owntv.core.player.ExternalPlayerLauncher(androidContext()) }
    // store, sourceDao, epgRepository
    single { tv.own.owntv.core.epg.EpgMigration(get(), get(), get()) }
    single { M3uParser() }
    single { XtreamClient(get()) }
    // Stalker portal: protocol client on the shared OkHttpClient + in-memory sessions.
    single { tv.own.owntv.core.stalker.StalkerClient(get()) }
    single { tv.own.owntv.core.stalker.StalkerAuthManager(get()) }
    single { tv.own.owntv.core.stalker.StreamUrlResolver(get(), get()) }
    // The portal's own guide — the only EPG a Stalker portal that publishes no XMLTV has.
    single { tv.own.owntv.core.stalker.StalkerEpgLoader(get(), get()) }
    // http, xtreamClient, stalkerAuth — the Test button behind each saved playlist row.
    single { tv.own.owntv.core.repository.SourceTester(get(), get(), get()) }
    // Measuring how many streams a provider really allows, for the ones that never say.
    single { tv.own.owntv.core.live.ConnectionProbe(get()) }
    single { tv.own.owntv.core.live.ProbeChannelSource(get(), get(), get(), get(), get()) }
    single { tv.own.owntv.core.live.ConnectionLimits(get(), get(), get(), get()) }
    // TMDB metadata enrichment: one provider, three tiers resolved from SettingsRepository.
    // Pauses a TMDB key that TMDB refuses (401/403) or throttles (429).
    single { tv.own.owntv.core.metadata.TmdbBackoff() }
    single<tv.own.owntv.core.metadata.MetadataProvider> {
        tv.own.owntv.core.metadata.TmdbProvider(get(), get(), get())
    }
    // provider, metadataDao, settings, overrideStore — the on-demand resolve + cache orchestrator.
    single { tv.own.owntv.core.metadata.EffectiveRatingRebuilder(get<tv.own.owntv.core.database.OwnTVDatabase>().effectiveRatingDao(), get()) }
    single { tv.own.owntv.core.metadata.EffectiveRatingScheduler(androidContext()) }
    single { tv.own.owntv.core.metadata.MetadataRepository(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single { tv.own.owntv.core.metadata.ImdbRatingsImporter(get(), get(), get()) }
    single {
        tv.own.owntv.core.home.mono.VideoResolutionStore(
            get(), kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO),
        )
    }
    single { tv.own.owntv.core.home.mono.VideoResolutionRecorder(get()) }
    single { tv.own.owntv.core.home.mono.LiveQualityRecorder(get()) }
    single {
        val sourceDao = get<tv.own.owntv.core.database.dao.SourceDao>()
        val xtream = get<tv.own.owntv.core.parser.XtreamClient>()
        val metadata = get<tv.own.owntv.core.metadata.MetadataRepository>()
        tv.own.owntv.core.home.mono.MonoDetailsEnricher(
            complete = { row -> metadata.completeDetails(row, withTrailers = true) },
            resolutions = get(),
            sources = { id -> sourceDao.getById(id) },
            vodInfoSize = { source, vodId -> xtream.vodVideoSize(source, vodId) },
        )
    }
    single { tv.own.owntv.core.metadata.ImdbRatingsScheduler(androidContext()) }
    single { tv.own.owntv.core.metadata.OriginalLanguageLookup(get(), get(), get()) }
    // Gates the TMDB Trending download to once a day per playlist and holds the shared
    // candidate list; deliberately DataStore, not Room (derived state, no migration, no backup).
    single { tv.own.owntv.core.trending.TrendingScheduleStore(androidContext()) }
    single { tv.own.owntv.core.trending.TmdbListStore(androidContext()) }
    single { tv.own.owntv.core.trending.TmdbListRepository(get(), get(), get(), get(), get()) }
    single { tv.own.owntv.core.trending.TrendingRepository(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    single<tv.own.owntv.core.catalog.ColonPrefixStore> { tv.own.owntv.core.catalog.PlaylistColonPrefixStore(androidContext()) }
    single { tv.own.owntv.core.database.CatalogNormStore(get()) }
    single<tv.own.owntv.core.catalog.NormRebuildStore> { get<tv.own.owntv.core.database.CatalogNormStore>() }
    single { tv.own.owntv.core.catalog.CatalogNormRebuilder(store = get(), prefixStore = get()) }
    single {
        val settings = get<tv.own.owntv.core.settings.SettingsRepository>()
        val epgDao = get<tv.own.owntv.core.database.OwnTVDatabase>().epgDao()
        tv.own.owntv.core.epg.EpgNormRebuilder(
            readVersion = { settings.epgNormVersion() },
            writeVersion = { settings.setEpgNormVersion(it) },
            nextBatch = { afterId, limit -> epgDao.normBatch(afterId, limit) },
            update = { id, name, normId -> epgDao.updateNorm(id, name, normId) },
        )
    }
    single { tv.own.owntv.core.trending.TrendingConfigObserver(androidContext(), get(), get(), get(), get()) }
    // Per-content TMDB name overrides: DataStore side-store, no Room schema change.
    single { tv.own.owntv.core.metadata.MetadataOverrideStore(androidContext()) }
    // OpenSubtitles: Direct REST client + Keystore-sealed
    // per-profile sessions + the sign-in/out orchestrator with one-shot silent re-login.
    single { tv.own.owntv.core.subtitles.OpenSubtitlesClient(get(), get()) }
    single { tv.own.owntv.core.subtitles.OpenSubtitlesAuthStore(androidContext()) }
    single { tv.own.owntv.core.subtitles.OpenSubtitlesAccountManager(get(), get()) }
    // context, client, accountManager, okHttpClient, subtitleDao — search/download/cache orchestration
    single { tv.own.owntv.core.subtitles.SubtitleRepository(androidContext(), get(), get(), get(), get()) }
    single { WeatherRepository(get(), get()) }
    // Skip intro & credits: TheIntroDB straight from the device on the shared client (its terms forbid a
    // server in between), answers kept in memory only. The user's own key is read per lookup.
    single { tv.own.owntv.core.skip.TheIntroDbClient(get()) }
    single {
        val client = get<tv.own.owntv.core.skip.TheIntroDbClient>()
        val settings = get<tv.own.owntv.core.settings.SettingsRepository>()
        tv.own.owntv.core.skip.SkipSegmentRepository(lookup = { key, durationMs ->
            client.media(key.tmdbId, key.season, key.episode, durationMs, settings.theIntroDbApiKeyInUse())
        })
    }
    single { tv.own.owntv.core.skip.TheIntroDbAccount(get(), get(), get()) }
    // client, metadata, settings — the long-press "Check TheIntroDB" in both apps.
    single { tv.own.owntv.core.skip.TheIntroDbCheck(get(), get(), get()) }
    // The service check of the settings: asks each service once, only when the page asks.
    single {
        tv.own.owntv.core.health.ServiceCheck(
            tv.own.owntv.core.health.AppServiceProbes(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()),
        )
    }
    // Sports Hub: ESPN straight from the device on the shared client (no Worker, no key). Lazy like
    // everything here — none of it exists, let alone fetches, until a sports screen asks (startup zero-work).
    single<tv.own.owntv.core.sports.SportsSource> { tv.own.owntv.core.sports.EspnSportsSource(get()) }
    single { tv.own.owntv.core.sports.SportsRefreshPolicy() }
    single { tv.own.owntv.core.sports.SportsGate(get()) }
    single {
        val settings = get<tv.own.owntv.core.settings.SettingsRepository>()
        tv.own.owntv.core.sports.SportsRepository(
            source = get(),
            policy = get(),
            gate = get(),
            // The active profile's follow list (every catalogue league with "All sports").
            followed = settings.activeSportsConfig.map { it.followedLeagues() },
            liveRefreshSeconds = settings.activeSportsConfig.map { it.liveRefreshSeconds },
            autoRebuild = settings.activeSportsConfig.map { it.autoRebuild },
            dataDir = androidContext().filesDir,
            activity = get(),
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default),
        ).also { repository ->
            // Goal alerts re-arm from every board built — and so start only with the repository, never at launch.
            get<tv.own.owntv.core.sports.MatchAlertScheduler>()
                .follow(repository.board, settings.activeSportsConfig)
        }
    }
    single {
        val settings = get<tv.own.owntv.core.settings.SettingsRepository>()
        tv.own.owntv.core.sports.SportsCalendar(
            source = get(),
            gate = get(),
            board = get<tv.own.owntv.core.sports.SportsRepository>().board,
            followed = settings.activeSportsConfig.map { it.followedLeagues() },
            refreshDays = settings.activeSportsConfig.map { it.calendarRefreshDays },
            dataDir = androidContext().filesDir,
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default),
        )
    }
    single { tv.own.owntv.core.sports.SportsTeams(get(), get(), get()) }
    // "Where is it live": the database reads (Search's own channel ↔ guide mapping) and the cached ranking.
    single<tv.own.owntv.core.sports.WatchData> {
        tv.own.owntv.core.sports.RoomWatchData(get(), get(), get(), get(), get(), get(), get(), get())
    }
    single { tv.own.owntv.core.sports.WatchReader(get()) }
    single { tv.own.owntv.core.sports.SportOnChannels(get()) }
    single { tv.own.owntv.core.sports.SportsActivityTracker() }
    // Goal alerts (phone): state file in filesDir so a cache clear cannot drop a match being watched.
    single { tv.own.owntv.core.sports.MatchNotifications(androidContext(), get()) }
    single {
        tv.own.owntv.core.sports.MatchAlertScheduler(androidContext(), get(), java.io.File(androidContext().filesDir, "sports"))
    }
    single { tv.own.owntv.core.sports.SportsAlertsSetup(androidContext(), get(), get(), get(), get(), get()) }
    // Per-item VOD engine pins made with the player's gear toggle (VOD counterpart of ForceMpvStore).
    single { tv.own.owntv.core.player.VodEngineStore(androidContext(), get()) }
    // Remote (companion) add-source LAN server — one shared instance for Setup + Settings.
    single { tv.own.owntv.core.companion.CompanionController(androidContext(), get()) }
    // Local sync between two OwnTV devices on the same Wi-Fi. The payload is a
    // backup container, the listener is the companion server, and the merge is the restore path —
    // what is new here is the client, the pairing and the discovery.
    single { tv.own.owntv.core.sync.local.PairedDeviceStore(androidContext()) }
    single { tv.own.owntv.core.sync.local.LocalSyncClient() }
    single { tv.own.owntv.core.sync.local.LocalSyncDiscovery(androidContext()) }
    single {
        tv.own.owntv.core.sync.local.LocalSyncManager(
            context = androidContext(),
            companion = get(),
            backups = get(),
            paired = get(),
            client = get(),
            discovery = get(),
            autoSync = get(),
            autoServer = get(),
            settings = get(),
            profileDao = get(),
        )
    }
    // Automatic sync with paired devices: its agreements, the paired-only listener on its own port,
    // the passes, and the moments they are tried. The listener and the runner each announce or look
    // for the automatic-sync service, never the manual one.
    single { tv.own.owntv.core.sync.local.LocalAutoSyncStore(androidContext(), get()) }
    single { tv.own.owntv.core.sync.local.AutoSyncLocks() }
    single { tv.own.owntv.core.sync.local.LocalAutoSyncClient() }
    single { tv.own.owntv.core.sync.local.AutoSyncTransfer(get(), get(), get()) { androidContext().cacheDir } }
    single {
        tv.own.owntv.core.sync.local.LocalAutoSyncServer(
            store = get(),
            paired = get(),
            transfer = get(),
            locks = get(),
            discovery = tv.own.owntv.core.sync.local.LocalSyncDiscovery(androidContext(), tv.own.owntv.core.sync.local.LocalSyncDiscovery.AUTO_SERVICE_TYPE),
            deviceName = { tv.own.owntv.core.sync.local.localDeviceName(androidContext()) },
        )
    }
    single {
        tv.own.owntv.core.sync.local.LocalAutoSyncRunner(
            store = get(),
            paired = get(),
            client = get(),
            transfer = get(),
            locks = get(),
            discovery = tv.own.owntv.core.sync.local.LocalSyncDiscovery(androidContext(), tv.own.owntv.core.sync.local.LocalSyncDiscovery.AUTO_SERVICE_TYPE),
        )
    }
    single { tv.own.owntv.core.sync.work.LocalAutoSyncScheduler(androidContext()) }
    single { tv.own.owntv.core.sync.work.LocalAutoSyncStarter(androidContext(), get(), get(), get()) }
    single { BulkInsertHelper(get()) }
    single {
        tv.own.owntv.core.sync.ImportFinalizer(
            channelDao = get(),
            movieDao = get(),
            seriesDao = get(),
            db = get(),
            bulkInsertHelper = get(),
            metadataDao = get(),
            epgSourceStore = get(),
            normStore = get(),
            colonPrefixStore = get(),
            catalogSyncScheduler = get(),
            effectiveRatingScheduler = get(),
        )
    }
    // context, channelDao, movieDao, seriesDao, profileDao, favoriteDao, historyDao, progressDao,
    // contentOrderDao, customCategoryDao, seriesSortOrderDao, tombstoneDao, db
    single { UserDataResolver(androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    // The one place a user deletion is written: it records the tombstone local sync needs and does
    // the delete in the same transaction. db, favoriteDao, historyDao, progressDao, customCategoryDao, userData
    single { tv.own.owntv.core.backup.UserDataWriter(get(), get(), get(), get(), get(), get()) }
    // sourceDao, syncManager, userDataResolver, channelDao, movieDao, seriesDao, categoryDao
    single { SourceRepository(get(), get(), get(), get(), get(), get(), get(), playbackQuirkDao = get(), playbackPrefsDao = get(), colonPrefixStore = get(), videoResolutionDao = get()) }
    // sourceDao, stalkerAuthManager, catalogSyncScheduler, importFinalizer
    single { tv.own.owntv.core.repository.SourceEditor(get(), get(), get(), get()) }
    // settings, sourceRepository, channelDao, movieDao, seriesDao
    single { tv.own.owntv.core.nav.NavVisibility(get(), get(), get(), get(), get()) }
    single {
        SyncManager(
            context = androidContext(),
            sourceDao = get(),
            categoryDao = get(),
            channelDao = get(),
            movieDao = get(),
            seriesDao = get(),
            xtream = get(),
            m3u = get(),
            http = get(),
            bulkInsertHelper = get(),
            stalkerClient = get(),
            stalkerAuth = get(),
            activityTracker = get(),
            customize = get(),
            settings = get(),
            connectionLimits = get(),
            catalogBackfillDao = get(),
            catalogSyncScheduler = get(),
            catalogPriority = get(),
            metadataDao = get(),
            colonPrefixStore = get(),
        )
    }
    // App-wide "sync running" signal for the shell status pill (every sync funnels through SyncManager).
    // Which VOD category the user is looking at, so the lazy-catalogue drain serves it first.
    single { tv.own.owntv.core.sync.CatalogPriority(get(), get()) }
    // settings, sourceDao, catalogBackfillDao — Home's "library still loading" note, in both apps.
    single { tv.own.owntv.core.sync.LibraryLoading(get(), get(), get()) }
    // The drain comes back soon after playback stops instead of waiting out its retry delay.
    // createdAtStart: it has to be listening before the first playback closes.
    single(createdAtStart = true) {
        val scheduler: CatalogSyncScheduler = get()
        tv.own.owntv.core.sync.BackfillResume(get(), { sourceId ->
            scheduler.enqueueCatalogBackfill(
                sourceId,
                initialDelayMinutes = tv.own.owntv.core.sync.BackfillResume.RESUME_DELAY_MINUTES,
                onlyIfWaiting = true,
            )
        })
    }
    single { tv.own.owntv.core.sync.SyncActivityTracker() }
    // Same idea for EPG: EpgSyncWorker reports started/progress/finished here so the pill also reflects
    // guide/EPG downloads (manual resync from Settings, auto startup refresh, …).
    single { tv.own.owntv.core.sync.EpgActivityTracker() }
    single { tv.own.owntv.core.sync.TrendingActivityTracker() }
    // epgDao, httpClient, xtreamClient, channelDao, customize, settings, context, db, bulkInsertHelper
    single {
        EpgRepository(
            epgDao = get(),
            http = get(),
            xtream = get(),
            channelDao = get(),
            customize = get(),
            settings = get(),
            context = androidContext(),
            db = get(),
            bulkInsertHelper = get(),
            sourceDao = get(),
            stalkerEpg = get(),
            guideFilter = get(),
        )
    }
    // "Use the provider's guide" of every playlist, asked by everything that shows, asks for or refreshes a guide.
    single {
        tv.own.owntv.core.epg.GuideSourceFilter(
            sources = get<tv.own.owntv.core.database.dao.SourceDao>().observeAll(),
            feeds = get<tv.own.owntv.core.epg.EpgSourceStore>().sources,
            // Looked up when it is asked: the repository reads this filter itself.
            guideUrls = { get<EpgRepository>().guideUrls(it) },
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default),
        )
    }
    single { tv.own.owntv.core.epg.GuideCandidates(get(), get()) }
    single { tv.own.owntv.core.epg.ArchiveGuideFiller(get()) }
    // channelDao, categoryDao, sourceDao, profileDao, customize, settings
    single { tv.own.owntv.core.live.ChannelVersions(get(), get(), get(), get(), get(), get(), get()) }
    // seriesDao, sourceDao, xtreamClient, userDataResolver, stalkerClient, stalkerAuthManager
    single { SeriesRepository(get(), get(), get(), get(), get(), get()) }
    // sourceDao, movieDao, seriesDao, progressDao
    single { LauncherRecommendationPlanner(get(), get(), get(), get(), get(), get(), get(), get()) }
    // sourceDao, channelDao, movieDao, seriesDao, progressDao
    single { LauncherLaunchResolver(get(), get(), get(), get(), get(), get(), get(), get()) }
    // context, sourceDao, channelDao, movieDao, seriesDao, progressDao, tvProviderProgramDao, customize, settings, localeStore
    single { TvHomeRepository(androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), LiveLogoPosterArt(androidContext(), get())) }
    // planner, resolver, tvHomeRepository
    single { LauncherIntegrationRepository(get(), get()) }
    // Who currently holds a stream on which playlist. Multiview tiles and recordings spend the same
    // provider connections, so both count against one register.
    single { tv.own.owntv.core.live.OpenStreamRegistry() }
    // What the user is actually watching. Separate from the register above on purpose — see the
    // class doc: that one is the connection budget, this one is a playback signal.
    single { tv.own.owntv.core.live.WatchSession() }
    // Same idea as the sync trackers: the download engine reports its running transfer here so the
    // shell's status pill can show it in both apps.
    single { tv.own.owntv.core.download.DownloadActivityTracker() }
    // downloadDao, okHttpClient, sourceDao, movieDao, seriesDao, streamUrlResolver, activityTracker
    // (the middle four are D-3: Stalker downloads resolve the stored cmd at download-start time),
    // then watchSession, openStreamRegistry, settings — the streams a download must leave free
    single { tv.own.owntv.core.download.DownloadServerProfileStore(androidContext()) }
    single { tv.own.owntv.core.download.DownloadServer(get(), get()) }
    single { tv.own.owntv.core.download.DownloadDestination(get(), get(), get()) }
    single { tv.own.owntv.core.files.RemoteFiles(get()) }
    single { tv.own.owntv.core.files.FilePlacePicker(androidContext(), get(), get(), get()) }
    single { tv.own.owntv.core.files.FilesDownload(androidContext(), get(), get(), get(), get(), get(), get()) }
    single { tv.own.owntv.core.download.DownloadPlayback(get(), get()) }
    single { DownloadEngine(androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    // context, downloadDao, settings, engine, watchSession
    single { DownloadManager(androidContext(), get(), get(), get(), get(), get(), get()) }
    // Watching vs downloading on a one-stream playlist. createdAtStart: it has to be listening before
    // the first playback opens, and nothing else would ask for it until an app's dialog does.
    single(createdAtStart = true) { tv.own.owntv.core.download.DownloadWatchGuard(get(), get(), get(), get(), get(), get()) }
    // The recording half of the same idea: several can run at once, so the tracker keeps a
    // line per running recording rather than a single active one.
    single { tv.own.owntv.core.recording.RecordingActivityTracker() }
    // recordingDao, okHttpClient, sourceDao, streamUrlResolver, openStreamRegistry, settings,
    // connectivity (the metered check that turns "not over mobile data" into a MISSED row rather
    // than a silent wait), tracker
    single {
        tv.own.owntv.core.recording.RecordingEngine(androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(), server = get())
    }
    // context, recordingDao — the AlarmManager half. Exact alarms where the user allows them,
    // inexact plus a bigger head start where they do not.
    single { tv.own.owntv.core.recording.RecordingScheduler(androidContext(), get()) }
    // context, recordingDao, sourceDao, settings, openStreamRegistry, engine, scheduler,
    // channelDao + epgDao (series rules: "every showing of this title on this channel" has to read
    // the guide to find out what the showings are)
    // `createdAtStart` is the fix for a defect found on a real television: some manufacturers'
    // auto-start policies never deliver BOOT_COMPLETED to an app the user has not "allowed", so
    // RecordingBootReceiver simply does not run and a recording scheduled across a reboot is never
    // re-armed. Nothing in the app can make an OEM deliver that broadcast — but opening the app is
    // something the user does anyway, and `RecordingManager.init` already re-arms everything and
    // marks what was missed. Left lazy, that only happened once a screen that injects it was opened,
    // which on such a television could be never. Eager, every launch repairs the timers.
    //
    // Safe for a cold start: the constructor sets a flag and launches one background coroutine; the
    // only database read is `recordings` — a handful of rows — and it happens off the main thread.
    single(createdAtStart = true) {
        tv.own.owntv.core.recording.RecordingManager(
            androidContext(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
        )
    }
    // Programme reminders: context, reminderDao — then reminderDao, scheduler. Eager for the
    // same reason as RecordingManager: every launch re-arms, whether or not BOOT_COMPLETED arrived.
    single { tv.own.owntv.core.reminder.ReminderScheduler(androidContext(), get()) }
    single(createdAtStart = true) { tv.own.owntv.core.reminder.ReminderManager(get(), get()) }
    // profileDao, sourceDao, settings, customizationStore, userDataResolver, epgSourceStore,
    // forceMpvStore, vodEngineStore, db, metadataOverrideStore, metadataDao, openSubtitlesAuthStore,
    // backgroundsDir (same folder ingestBackgroundImage writes to — the .own container carries the wallpaper),
    // subtitlesDir (SubtitleRepository's shared cache — the container carries the subtitle files too)
    single {
        BackupManager(
            get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(),
            java.io.File(androidContext().filesDir, "backgrounds"),
            java.io.File(androidContext().filesDir, "subtitles"),
            get(),
            get(),
        )
    }
    // profileDao, sourceDao, settings, launcherIntegration, openSubtitlesAccounts — creating,
    // editing, switching and deleting a profile, shared by both apps' profile gates.
    single { tv.own.owntv.core.profile.ProfileAvatarStore(androidContext()) }
    single { tv.own.owntv.core.profile.ProfileProtection(get(), get(), get(), get()) }
    single { tv.own.owntv.core.profile.ProfileManager(get(), get(), get(), get(), get(), get(), get()) }
    // context, okHttpClient — in-app updates from GitHub Releases
    single { UpdateManager(androidContext(), get(), get()) }
    single { CatalogSyncScheduler(androidContext()) }
    single { EpgSyncScheduler(androidContext()) }
    // customize, epgRepository, epgDao, epgSourceStore, epgSyncScheduler — every guide match, both apps.
    single { tv.own.owntv.core.epg.GuideMatches(get(), get(), get(), get(), get(), get()) }
    // settings, sourceRepository, profileDao, catalogSyncScheduler, epgSyncScheduler, epgSourceStore,
    // epgDao, importFinalizer, vodResort — the Auto refresh settings, run by both apps on start and resume.
    single { tv.own.owntv.core.sync.AutoRefresh(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    // settings, sourceDao, channelDao, catalogSyncScheduler, importFinalizer
    single { tv.own.owntv.core.sync.M3uVodResort(get(), get(), get(), get(), get()) }
    // profileDao, sourceDao, sourceRepository, backup, settings, connectivity, importFinalizer,
    // launcherIntegration, catalogSyncScheduler, stalkerAuth, xtreamClient, context — onboarding: add a
    // source, sync it, undo it when it fails. Factory, not single: each wizard run owns its own state machine.
    factory { tv.own.owntv.core.setup.SourceImporter(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), androidContext()) }
    // Local-only titles for the "Who is watching?" start screen.
    single {
        tv.own.owntv.core.home.GateTitlesReader(
            movieDao = get(),
            seriesDao = get(),
            categoryDao = get(),
            customize = get(),
            sourceDao = get(),
            settings = get(),
            profileDao = get(),
            trendingDao = get(),
            metadataDao = get(),
        )
    }
}
