package tv.own.owntv.di

import kotlinx.coroutines.flow.map
import tv.own.owntv.features.sports.SportsPlayback
import tv.own.owntv.features.pip.PictureInPicture
import tv.own.owntv.features.sports.SportsSettingsViewModel
import tv.own.owntv.features.sports.SportsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import tv.own.owntv.features.more.MoreCountsViewModel
import tv.own.owntv.features.shell.RailCountsViewModel
import org.koin.dsl.module
import org.koin.android.ext.koin.androidContext
import org.koin.core.qualifier.named
import tv.own.owntv.core.customize.CategoryLockView
import tv.own.owntv.core.customize.CategoryUnlockSession
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.customize.CustomizeItemsViewModel
import tv.own.owntv.features.customize.CustomizeViewModel
import tv.own.owntv.features.settings.lock.SettingsPinViewModel
import tv.own.owntv.features.downloads.DownloadsViewModel
import tv.own.owntv.features.recordings.RecordingsViewModel
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.core.content.SearchReader
import tv.own.owntv.core.home.HomeFeedReader
import tv.own.owntv.core.home.NewReleasesReader
import tv.own.owntv.core.live.GuideReader
import tv.own.owntv.core.live.LiveEpgReader
import tv.own.owntv.features.home.HomeViewModel
import tv.own.owntv.features.home.foryou.ForYouViewModel
import tv.own.owntv.features.vod.mono.MonoVodHubViewModel
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.mono.LivePageViewModel
import tv.own.owntv.features.live.mono.TimetableViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.profiles.ProfileGateSessionViewModel
import tv.own.owntv.features.profiles.ProfilesViewModel
import tv.own.owntv.features.search.SearchViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.settings.LocalAutoSyncViewModel
import tv.own.owntv.features.settings.LocalSyncViewModel
import tv.own.owntv.features.settings.BackupViewModel
import tv.own.owntv.features.settings.ChannelNameCleanupViewModel
import tv.own.owntv.features.settings.DeleteSubtitlesViewModel
import tv.own.owntv.features.settings.EpgSourcesViewModel
import tv.own.owntv.features.settings.HomeSettingsViewModel
import tv.own.owntv.features.settings.LanguageSettingsViewModel
import tv.own.owntv.features.settings.OpenSubtitlesViewModel
import tv.own.owntv.features.settings.PlayerButtonsSettingsViewModel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.setup.DisplaySizeViewModel
import tv.own.owntv.features.setup.SetupViewModel
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.features.subtitles.FolderSubtitleViewModel
import tv.own.owntv.features.subtitles.SubtitleSearchViewModel
import tv.own.owntv.features.details.SimilarMoviesReader
import tv.own.owntv.features.details.SimilarSeriesReader

/** The customizations with every lock closed, whatever the PIN has opened. */
internal val CLOSED_LOCKS = named("closed_locks")

/**
 * Root Koin module. Each feature will contribute its own bindings as the app grows;
 * for now this wires settings persistence and the shell view model.
 *
 * ViewModels are bound with `viewModelOf(::X)` constructor references, never positional `get()`
 * lists: with 15-23 parameters, a positional list only has to *count* right, so inserting or
 * reordering two same-typed parameters would silently swap two dependencies at runtime with no
 * compile error and no Koin error. A constructor reference binds by the declared constructor, so
 * reordering is safe and a missing binding fails immediately, naming the type.
 */
val appModule = module {
    viewModelOf(::ShellViewModel)
    // Home's rails are core's, shared with the phone app; the view model only decorates them.
    // LiveEpgReader is registered because GuideReader now needs one: a guide row whose stored data
    // has run out falls back to the provider's short-EPG, which is this reader's to fetch. One
    // instance, so the grid, the Live rows and the preview pane share its cache instead of each
    // asking the provider the same question.
    singleOf(::LiveEpgReader)
    singleOf(::GuideReader)
    singleOf(::SearchReader)
    // For the screens that show no category (Home, the hubs, Library, More, Downloads): what the PIN opened
    // for the category on screen stays hidden there, so nothing has to disappear from them afterwards.
    single(CLOSED_LOCKS) { CustomizationStore(androidContext(), CategoryLockView(get(), CategoryUnlockSession(), get())) }
    single { 
        HomeFeedReader(
            planner = get(), movieDao = get(), seriesDao = get(), channelDao = get(), categoryDao = get(), customize = get(CLOSED_LOCKS),
            sourceDao = get(), settings = get(), profileDao = get(), trendingDao = get(), guide = get(),
        )
    }
    singleOf(::NewReleasesReader)
    singleOf(::SimilarMoviesReader)
    singleOf(::SimilarSeriesReader)
    // Sports Hub: which match the playing channel came from. Lazy; nothing runs until it is asked.
    singleOf(::SportsPlayback)
    // Picture-in-picture when leaving the app: one instance shared by the activity and the shell.
    singleOf(::PictureInPicture)
    // Process-long scope for work that must outlive the screen that started it (a first-run restore).
    single<kotlinx.coroutines.CoroutineScope> {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default)
    }
    single {
        tv.own.owntv.features.vod.mono.StoredSeasonCounts(
            scope = get(),
            read = { ids -> get<tv.own.owntv.core.database.dao.SeriesDao>().storedSeasonCounts(ids).associate { it.seriesId to it.seasonCount } },
            episodesChanged = get<tv.own.owntv.core.database.OwnTVDatabase>().invalidationTracker
                .createFlow("episodes", emitInitialState = false).map { },
        )
    }
    single<tv.own.owntv.features.home.ContinueLookup> {
        tv.own.owntv.features.home.DaoContinueLookup(get(), get(), get())
    }
    single { tv.own.owntv.features.vod.mono.MetadataLanguage(settings = get(), scope = get()) }
    single { tv.own.owntv.features.vod.mono.MonoBrowseSettings(settings = get(), scope = get()) }
    single { tv.own.owntv.features.search.SearchLayoutStore(androidContext()) }
    viewModel {
        HomeViewModel(
            feed = get(),
            movieDao = get(),
            seriesDao = get(),
            channelDao = get(),
            sourceDao = get(),
            settings = get(),
            profileDao = get(),
            heroPreviewEngine = get(),
            historyDao = get(),
            progressDao = get(),
            metadata = get(),
            trendingDao = get(),
            favoriteDao = get(),
            userDataWriter = get(),
            customize = get(CLOSED_LOCKS),
            libraryLoading = get(),
            gate = get(),
        )
    }
    viewModelOf(::ForYouViewModel)
    viewModel {
        MonoVodHubViewModel(
            movieDao = get(),
            seriesDao = get(),
            categoryDao = get(),
            profileDao = get(),
            sourceDao = get(),
            progressDao = get(),
            favoriteDao = get(),
            settings = get(),
            customize = get(CLOSED_LOCKS),
            metadata = get(),
            database = get(),
            seasonCounts = get(),
        )
    }
    viewModelOf(::SetupViewModel)
    viewModelOf(::DisplaySizeViewModel)
    // Takes a Context first; Koin resolves it from androidContext().
    //
    // Spelled out rather than `viewModelOf(::LiveViewModel)`: that reflective helper is generated for
    // up to 22 constructor parameters and this class now has 27. The failure is a "none of the
    // following candidates is applicable" at the call above, which says nothing about arity — hence
    // this note. Every argument is resolved by type, so the order here does not matter.
    viewModel {
        LiveViewModel(
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
        )
    }
    viewModel {
        MovieViewModel(
            movieDao = get(),
            effectiveRatingDao = get(),
            catalogPriority = get(),
            categoryDao = get(),
            favoriteDao = get(),
            historyDao = get(),
            userDataWriter = get(),
            progressDao = get(),
            profileDao = get(),
            sourceDao = get(),
            settings = get(),
            customize = get(),
            player = get(),
            downloadManager = get(),
            launcherIntegrationRepository = get(),
            contentOrderDao = get(),
            customCategoryDao = get(),
            metadata = get(),
            externalPlayerLauncher = get(),
            streamUrlResolver = get(),
            subtitleController = get(),
            skip = get(),
            jellyfinProgress = get(),
            detailsEnricher = get(),
            gate = get(),
        )
    }
    viewModelOf(::SportsViewModel)
    viewModelOf(::SportsSettingsViewModel)
    viewModelOf(::LivePageViewModel)
    viewModelOf(::TimetableViewModel)
    viewModelOf(::PlayerButtonsSettingsViewModel)
    // 24 constructor parameters — past the highest arity Koin's `*Of` DSL generates; named
    // arguments for the same reason as the binding below.
    viewModel {
        SeriesViewModel(
            seriesDao = get(), effectiveRatingDao = get(), catalogPriority = get(), categoryDao = get(), favoriteDao = get(),
            historyDao = get(), userDataWriter = get(), progressDao = get(), profileDao = get(),
            sourceDao = get(), seriesRepository = get(), settings = get(), customize = get(),
            player = get(), downloadManager = get(), launcherIntegrationRepository = get(),
            contentOrderDao = get(), customCategoryDao = get(), seriesSortOrderDao = get(),
            metadata = get(), externalPlayerLauncher = get(), streamUrlResolver = get(),
            subtitleController = get(), skip = get(), detailsEnricher = get(), database = get(), gate = get(),
        )
    }
    viewModelOf(::SearchViewModel)
    viewModelOf(::ProfilesViewModel)
    // Activity-scoped session state for the profile gate (configuration-only retention, no saved
    // state — see ProfileGateSessionViewModel).
    viewModelOf(::ProfileGateSessionViewModel)
    // 24 constructor parameters — past the highest arity Koin's `*Of` DSL generates, so this one
    // binding stays explicit. Named arguments give it the same guarantee viewModelOf gives the rest:
    // reordering the constructor is safe, and adding a parameter is a compile error here, not a
    // silently mis-wired dependency at runtime.
    viewModel {
        SettingsViewModel(
            profileDao = get(),
            sourceDao = get(),
            sourceRepository = get(),
            settings = get(),
            importFinalizer = get(),
            channelDao = get(),
            categoryDao = get(),
            customizationStore = get(),
            navVisibility = get(),
            userDataWriter = get(),
            epgRepository = get(),
            epgSourceStore = get(),
            launcherIntegrationRepository = get(),
            catalogSyncScheduler = get(),
            imdbRatingsScheduler = get(),
            okHttpClient = get(),
            metadataProvider = get(),
            metadataRepository = get(),
            tmdbBackoff = get(),
            stalkerAuth = get(),
            stalkerClient = get(),
            xtreamClient = get(),
            sourceTester = get(),
            companion = get(),
            vodEngineStore = get(),
            forceMpvStore = get(),
            playbackPrefs = get(),
            connectionLimits = get(),
            player = get(),
            livePreview = get(),
            enginePool = get(),
            importer = get(),
            sourceEditor = get(),
            theIntroDb = get(),
        )
    }
    viewModelOf(::LocalSyncViewModel)
    viewModelOf(::LocalAutoSyncViewModel)
    viewModelOf(::HomeSettingsViewModel)
    viewModelOf(::LanguageSettingsViewModel)
    viewModelOf(::OpenSubtitlesViewModel)
    viewModelOf(::DeleteSubtitlesViewModel)
    viewModelOf(::SubtitleSearchViewModel)
    viewModelOf(::FolderSubtitleViewModel)
    viewModel {
        DownloadsViewModel(
            appContext = get(),
            downloadDao = get(),
            movieDao = get(),
            seriesDao = get(),
            categoryDao = get(),
            profileDao = get(),
            customize = get(CLOSED_LOCKS),
            settings = get(),
            downloadManager = get(),
            player = get(),
            externalPlayerLauncher = get(),
            subtitleController = get(),
            metadata = get(),
            tracker = get(),
            playingFiles = get(),
            downloadPlayback = get(),
            gate = get(),
            fileCategories = get(),
        )
    }
    viewModel {
        RecordingsViewModel(
            appContext = get(),
            settings = get(),
            recordings = get(),
            player = get(),
            externalPlayerLauncher = get(),
            channelDao = get(),
            customize = get(CLOSED_LOCKS),
            playingFiles = get(),
            gate = get(),
            fileCategories = get(),
        )
    }
    // 24 constructor parameters — spelled out like LiveViewModel, past what viewModelOf generates.
    viewModel {
        EpgViewModel(
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
            get(),
        )
    }
    viewModelOf(::CustomizeViewModel)
    viewModelOf(::SettingsPinViewModel)
    viewModelOf(::CustomizeItemsViewModel)
    viewModelOf(::BackupViewModel)
    viewModelOf(::EpgSourcesViewModel)
    viewModelOf(::ChannelNameCleanupViewModel)
    // The counts the More rows and the Favourites / History tabs carry.
    viewModel {
        MoreCountsViewModel(
            channelDao = get(),
            movieDao = get(),
            seriesDao = get(),
            historyDao = get(),
            progressDao = get(),
            contentOrderDao = get(),
            userDataWriter = get(),
            guide = get(),
            customize = get(CLOSED_LOCKS),
            settings = get(),
            sourceDao = get(),
            localSync = get(),
            categoryDao = get(),
            profileDao = get(),
        )
    }
    // The counts beside the sections in the open Stage rail.
    viewModel {
        RailCountsViewModel(
            channelDao = get(),
            movieDao = get(),
            seriesDao = get(),
            downloadDao = get(),
            settings = get(),
            sourceDao = get(),
            historyDao = get(),
            progressDao = get(),
            profileDao = get(),
            categoryDao = get(),
            customize = get(CLOSED_LOCKS),
        )
    }
    viewModelOf(::CategoryLockViewModel)
    single { tv.own.owntv.features.settings.lock.MenuChangeGate(get()) }
}
