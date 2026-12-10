package app.shasha.tv.ui.theme

import androidx.compose.ui.graphics.Color

/*
 * Named colours used by screens. Values come from the generated [Tokens] (design/tokens.json).
 * The few marked "design source" are not in tokens.json but are used verbatim by the .dc.html sources.
 */
object ShashaColors {
    val Bg = Tokens.Colors.Bg
    val TextPrimary = Tokens.Colors.TextPrimary
    val TextSecondary = Tokens.Colors.TextSecondary
    val TextMuted = Tokens.Colors.TextMuted
    val TextFaint = Tokens.Colors.TextFaint
    /** Rail labels when expanded, design source Rail.dc.html. */
    val TextRail = Color(0xFFE8EDF2)
    /** Welcome body copy, design source Welcome.dc.html. */
    val TextBody = Color(0xFFD5DDE5)
    val Accent = Tokens.Colors.Accent
    val OnAccent = Tokens.Colors.AccentOnAccent
    val Live = Tokens.Colors.Live
    val OnLive = Tokens.Colors.LiveOn
    val Success = Tokens.Colors.Success
    val Warning = Tokens.Colors.Warning
    val Stremio = Tokens.Colors.Stremio
    val Cast = Tokens.Colors.Cast
    val DangerBg = Tokens.Colors.DangerBg
    val DangerFg = Tokens.Colors.DangerFg
    val Track = Tokens.Colors.Track
    val SwitchOff = Tokens.Colors.SwitchOff
    val Row = Tokens.Colors.Row
    val RowSelected = Tokens.Colors.RowSelected
    val Control = Tokens.Colors.Control
    val PanelSolid = Tokens.Colors.PanelSolid

    val ButtonPrimaryBg = Tokens.Colors.ButtonPrimaryBg
    val ButtonPrimaryFg = Tokens.Colors.ButtonPrimaryFg
    val ButtonSecondaryBg = Tokens.Colors.ButtonSecondaryBg
    val ButtonSecondaryBorder = Tokens.Colors.ButtonSecondaryBorder
    /** Focused secondary button, design source StyleGuide.dc.html (.24 / .30). */
    val ButtonSecondaryFocusedBg = Color(0x3DFFFFFF)
    val ButtonSecondaryFocusedBorder = Color(0x4DFFFFFF)

    val GlassBorder = Tokens.Colors.BorderGlass
    /** Phone panel border, design source Welcome.dc.html (.10). */
    val GlassBorderStrong = Color(0x1AFFFFFF)
    val Glass = Tokens.Colors.Glass
    val GlassStrong = Tokens.Colors.GlassStrong
    val GlassLight = Tokens.Colors.GlassLight
    val GlassPanel = Tokens.Colors.GlassPanel
    val GlassList = Tokens.Colors.GlassList
    val GlassRailRest = Tokens.Colors.GlassRailRest
    val GlassRailOpen = Tokens.Colors.GlassRailOpen
    /** Welcome feature tiles and phone panel, design source Welcome.dc.html (.70 / .88). */
    val Glass70 = Color(0xB3080B10)
    val Glass88 = Color(0xE0080B10)
    val Glass96 = Tokens.Colors.GlassRailOpen
    /** Language chip, design source Welcome.dc.html. */
    val ChipDark = Color(0x8005070A)
    val IconTile = Tokens.Colors.BorderGlass
    /** Hint bar background (Hints.dc.html: solid .92, over video .82). */
    val HintBarSolid = Color(0xEB05070A)
    val HintBarGlass = Color(0xD105070A)

    // Text on white cards (tour tips, ObTour.dc.html).
    val OnLightBody = Color(0xFF2A3442)
    val OnLightMuted = Color(0xFF55606C)
    val OnLightKicker = Color(0xFF2F6FD6)
    val OnLightFocusBg = Color(0x1405070A)
    val TourScrim = Color(0xBD030508)

    // White overlays used by progress tracks, dots and key caps (design rgba(255,255,255,a)).
    val White6 = Color(0x0FFFFFFF)
    val White10 = Color(0x1AFFFFFF)
    val White12 = Color(0x1FFFFFFF)
    val White14 = Color(0x24FFFFFF)
    val White16 = Color(0x29FFFFFF)
    val White7 = Color(0x12FFFFFF)
    val White13 = Color(0x21FFFFFF)
    val White20 = Color(0x33FFFFFF)
    val Glass74 = Color(0xBD080B10)
    val WarningSoft = Color(0x29FFB547)
    val Glass78 = Color(0xC7080B10)
    val Glass66 = Color(0xA8080B10)
    val Glass72 = Color(0xB8080B10)
    val KeyCap = Color(0xFF26313D)
    // Search and My list (Search.dc.html, Library.dc.html).
    val White9 = Color(0x17FFFFFF)
    val KeyFocused = Color(0x2E4CC2FF)
    val MicBadge = Color(0xFFC99A1C)
    val MicGlyph = Color(0xFF1A1405)
    val NewEpisode = Color(0xFFC3A8FF)
    val TabSelected = Color(0xFFE8EDF2)
    val ListChipSelected = Color(0xFFF2F5F8)
    val DashedBorder = Color(0x4DFFFFFF)
    // Launch & sync (Splash.dc.html): flat 55 % scrim and the faint decorative rings.
    val LaunchScrim = Color(0x8C05070A)
    val LaunchRing = Color(0xFF17212C)
    // "All set" scrim stops (ObDone.dc.html).
    val DoneScrimStart = Color(0xEB05070A)
    val DoneScrimMid = Color(0x9E05070A)
    val DoneScrimEnd = Color(0x7305070A)
    // Who's watching / Edit profile / PIN lock (Profiles, ProfileEdit, PinLock .dc.html).
    val ProfilesScrimStart = Color(0xCC05070A)
    val ProfilesScrimEnd = Color(0xB305070A)
    val ProfileNameIdle = Color(0xFFB6C2CE)
    val AddProfileTone = Color(0xFF1A2230)
    val TileScrim = Color(0xD905070A)
    val InputBg = Color(0x9905070A)

    // Live TV, player, quick zap, stream error (04-01, 05-01, 05-04, 06-03)
    val SurfaceSelected = Tokens.Colors.SurfaceSelected
    val SurfaceControl = Tokens.Colors.SurfaceControl
    val SurfacePanel = Tokens.Colors.SurfacePanel
    /** Secondary text on video panels (#B6C2CE). */
    val TextOnVideo = Color(0xFFB6C2CE)
    /** Live TV channel panel, 72 %. */
    val ChannelPanel = Color(0xB80B0F14)
    /** Live preview chip and quick-zap digits, 80–90 %. */
    val VideoChip = Color(0xCC0B0F14)
    val ZapPanel = Color(0xE60B0F14)
    val ZapHint = Color(0xD90B0F14)
    /** Player OSD bars (top 92 %, bottom 94 %). */
    val OsdTop = Color(0xEB0B0F14)
    val OsdBottom = Color(0xF00B0F14)
    /** Timeshift: what can be watched again (lighter than the played part). */
    val SeekAvailable = Color(0xFF2D4A63)
    val ErrorDialog = Color(0xEB0A0E14)
    val ErrorDialogBorder = Color(0x14FFFFFF)
    val ErrorIconBg = Color(0xFF3A2A14)
    val ErrorAutoBg = Color(0xFF0F2230)
    val VideoBg = Color(0xFF000000)
    /** Letter tiles for channels without a logo (design sample tones). */
    val LogoTones = listOf(
        Color(0xFF24476B), Color(0xFF2A4D55), Color(0xFF4A4424), Color(0xFF2F5A3A),
        Color(0xFF5A2F3A), Color(0xFF33335A), Color(0xFF3B2E5A),
    )
    val PinBg = Color(0xFF070A0E)
    val PinDialog = Color(0xF00A0E14)
    val PinKey = Color(0xFF1A222C)
    val PinKeyFocused = Color(0xFF1C2633)
    val PinIcon = Color(0xFF1F2A37)

    // TV guide and Catch-up (04-02, 04-03; Guide.dc.html, CatchUp.dc.html)
    val GuideScrimStart = Color(0xE605070A)
    val GuideScrimEnd = Color(0xCC05070A)
    val GuideBlock = Glass66
    val GuideLiveBlock = Tokens.Colors.SurfaceLiveCell
    val GuideFocusBlock = Tokens.Colors.SurfaceFocusCell
    val GuideHeaderLine = Color(0xFF1F2934)
    val GuideRowLine = Color(0xFF161D26)
    val GuideChip = White13
    val NowLine = Tokens.Colors.Live
    val Replay = Tokens.Colors.Success
    val CatchupPanel = Glass74
    val CatchupRow = Color(0x0FFFFFFF)
    val DayDisabled = Color(0x08FFFFFF)

    // Milestone 7: movies, series, Discover, Details, tracks, Up next (design/source/*.dc.html).
    val HeroScrimLeft = Color(0xEB05070A)
    val HeroScrimMid = Color(0xB305070A)
    val HeroScrimFade = Color(0x1A05070A)
    val HeroScrimBottom = Color(0xFF05070A)
    val HeroScrimBottomMid = Color(0xE005070A)
    val LibraryScrim = Color(0xF205070A)
    val LibraryScrimEnd = Color(0xDB05070A)
    val SearchPill = Color(0x8C05070A)
    val SearchPillBorder = Color(0x24FFFFFF)
    val CatalogChipOff = Color(0x8C05070A)
    val CategoryOn = Color(0x2E4CC2FF)
    val MetaChip = Color(0xFF0B0F14)
    val CardScrim = Color(0xD905070A)
    val PosterScrim = Color(0xE005070A)
    val StreamsPanel = Color(0xC7080B10)
    val StreamRow = Color(0x0DFFFFFF)
    val StreamRowOn = Color(0x244CC2FF)
    val SeasonOff = Color(0x8005070A)
    val Watched = Tokens.Colors.Success
    val TracksPanel = Color(0xF20B0F14)
    val TrackTabs = Color(0xFF141A22)
    val TrackRow = Color(0xFF141A22)
    val TrackRowOn = Color(0xFF1C2633)
    val RadioOff = Color(0xFF3A4654)
    val TrackChip = Color(0xFF1F2A37)
    val TrackDivider = Color(0xFF26313D)
    val SubtitleBox = Color(0xBF000000)
    val SubtitleYellow = Color(0xFFFFE14D)
    val UpNextBg = Color(0xFF0B0F14)
    val UpNextCard = Color(0xFF141A22)
    val CountdownBg = Color(0xCC0B0F14)
    val StremioTile = Color(0xFF6E56CF)
    val StremioCard = Color(0xC7161230)
    val ConnectedCard = Color(0xB3143C23)
    val ProgressTrack = Color(0x33FFFFFF)
    val CardBadge = Color(0xB305070A)
    val TextCardMeta = Color(0xFFC9D2DB)
    val KickerSeries = Color(0xFFC3A8FF)
    val DotOff = Color(0xFF5A6573)
    val StreamQualityPlain = Color(0x29FFFFFF)
    val StreamQualityOff = Color(0x1AFFFFFF)
    val StreamsBorder = Color(0x14FFFFFF)
    val TabsBg = Color(0x12FFFFFF)
    val PosterLoading = Color(0x0DFFFFFF)
    val StripScrimMid = Color(0x8C05070A)
    val DetailsScrimLeft = Color(0xF005070A)
    val DetailsScrimFaint = Color(0x5905070A)
    val DetailsScrimRight = Color(0x9905070A)
    val PerkCard = Color(0xA8080B10)
    /** 3.3 game card (HomeTonight): rgba(12,16,24,.9). */
    val GameCardBg = Color(0xE60C1018)
    /** 3.3 card and strip meta line: #93A0AE. */
    val GameCardMeta = Color(0xFF93A0AE)
    /** 3.3 compact sport strip card: rgba(20,10,12,.85), its kicker #E8C27A and line #A8979A. */
    val StripCardBg = Color(0xD9140A0C)
    val StripKicker = Color(0xFFE8C27A)
    val StripLine = Color(0xFFA8979A)
    /** 10.5 Edit Home: page scrim rgba(5,7,10,.78), the fixed hero card's gradient, gold, row lines. */
    val EditHomeScrim = Color(0xC705070A)
    val EditHomeHeroStart = Color(0xE60B1A44)
    val EditHomeHeroEnd = Color(0xD93A0F14)
    val EditHomeGold = Color(0xFFF2C14E)
    val EditHomeHeroLine = Color(0xFFC6D3E6)
    val EditHomeChevron = Color(0xFF8A96A3)
    val EditHomeIntro = Color(0xFFC9D2DB)
    val EditHomeRowOn = Color(0x244CC2FF)
    val EditHomeRow = Color(0x0DFFFFFF)
    val EditHomeRowBorder = Color(0x14FFFFFF)
    /** Row colour bars (EditHome.dc.html): MMA, The Games, Continue watching, Your channels, Films, other sports. */
    val RowFight = Color(0xFFFF7A5C)
    val RowGames = Color(0xFF7FD49B)
    val RowContinue = Color(0xFFC3A8FF)
    val RowChannels = Color(0xFFFF8A3D)
    val RowFilms = Color(0xFF6FD6E0)
    val RowOther = Color(0xFFFF9F43)

    // 1.6 What gets you excited? (ObFollow) and section 10: one colour per sport tab
    val SportFootball = Tokens.Colors.Accent
    val SportMma = Color(0xFFFF7A5C)
    val SportBasketball = Color(0xFFFF9F43)
    val SportEvents = Color(0xFF7FD49B)
    val SportTennis = Color(0xFFD7F25C)
    val SportMotorsport = Color(0xFFFF6A5C)
    val SportGolf = Color(0xFF7FD49B)
    val FollowKicker = Color(0xFFFF8A3D)
    val FollowScrimTop = Color(0xCC040816)
    val FollowScrimMid = Color(0xED05070A)
    val FollowPanel = Color(0xE60A0D13)
    val FollowTile = Color(0x0DFFFFFF)
    val FollowGroupNote = Color(0xFF6F7C89)
    val FollowRowSub = Color(0xFF93A0AE)
    val FollowHeroA = Color(0xFF0B1A44)
    val FollowHeroB = Color(0xFF14234F)
    val FollowHeroC = Color(0xFF3A0F14)
    val FollowHeroSub = Color(0xFFC6D3E6)
    val Gold = Color(0xFFF2C14E)

    // 10.1 Match night hero
    val GoldSoft = Color(0x29F2C14E)
    val GoldLine = Color(0x80F2C14E)
    val ClashSoft = Color(0x294CC2FF)
    val ClashLine = Color(0x8C4CC2FF)
    /** 3.3 clash hero: the two game tiles (navy fade), their hairline, the muted words. */
    val ClashTileTop = Color(0xFF0C1A3A)
    val ClashTileBottom = Color(0xFF08101F)
    val ClashTileLine = Color(0x24FFFFFF)
    val ClashVs = Color(0xFF8FA3BF)
    val ClashMuted = Color(0xFF93A0AE)
    val ClashBody = Color(0xFFD5DDE5)
    val ClashOnAccent = Color(0xFF05070A)
    val FightSoft = Color(0x29FF503C)
    val FightLine = Color(0x8CFF503C)
    // 10.4 The Games (HomeTonight.dc.html, isOly)
    val Games = Color(0xFF7FD49B)
    val GamesSoft = Color(0x297FD49B)
    val GamesLine = Color(0x8C7FD49B)
    val GamesCard = Color(0xB8050A10)
    val GamesCardLine = Color(0x1FFFFFFF)
    val GamesLineText = Color(0xFFD5DDE5)
    val GamesGoldChip = Color(0x33F2C14E)
    val GamesSilverChip = Color(0x2EC8D2DC)
    val GamesSilver = Color(0xFFD5DDE5)
    val GamesBronzeChip = Color(0x33CD7F32)
    val GamesBronze = Color(0xFFE3A36A)
    val GamesLive = Color(0xFFFF8A3D)
    val GamesChipText = Color(0xFF05070A)
    val GamesBadge = Color(0x1FFFFFFF)
    val GamesSky0 = Color(0xFF0A1A2E)
    val GamesSky1 = Color(0xFF0E2A3A)
    val GamesSky2 = Color(0xFF1E2A22)
    val GamesGlow = Color(0x61FFC45A)
    val GamesGlowSoft = Color(0x1FFF8C3C)
    val GamesRingBlue = Color(0xFF2F7DFF)
    val GamesRingGold = Color(0xFFF2C14E)
    val GamesRingGreen = Color(0xFF3DD68C)
    val GamesRingRed = Color(0xFFFF5A5A)
    val GamesShade = Color(0xD905070A)
    val GamesShadeSoft = Color(0x3305070A)
    val GamesShadeFloor = Color(0xF705070A)
    // 10.2 Fight night (HomeTonight.dc.html, isFight)
    val FightBg = Color(0xFF070304)
    val FightGlow = Color(0x6BFF3C28)
    val FightGlowDeep = Color(0x29A01414)
    val FightBeam = Color(0x38FFDCB4)
    val FightRing = Color(0xFFFF6A4D)
    val FightFloor = Color(0x14FFFFFF)
    val FightShade = Color(0xD9070304)
    val FightShadeSoft = Color(0x40070304)
    val FightShadeFloor = Color(0xF7060507)
    val FightCardLine = Color(0xFFE8C27A)
    val FightVs = Color(0xFFFF5A3C)
    val FightTimes = Color(0xFFE5D6D2)
    val FightTapeTile = Color(0x12FFFFFF)
    val FightTapeLabel = Color(0xFFB9A7A2)
    val FightTapeDot = Color(0xFF7E6B67)
    val FightRed = Color(0xFFFF5A3C)
    val FightRedDark = Color(0xFF1A0C0C)
    val FightBlue = Color(0xFF4C8DFF)
    val FightBlueDark = Color(0xFF0C1220)
    val FightCorner = Color(0xFF050506)
    val FightRedText = Color(0xFFFFB4A3)
    val FightBlueText = Color(0xFFB4CCFF)
    val MatchSub = Color(0xFFC6D3E6)
    val MatchVs = Color(0xFF8FA3BF)
    val MatchFact = Color(0x14FFFFFF)
    val MatchNight0 = Color(0x8C040A22)
    val MatchNight1 = Color(0xB804091E)
    val MatchNight2 = Color(0xF7040710)
    val MatchBeam = Color(0x52A0CDFF)
    val MatchGlow = Color(0x474678FF)
    val MatchGoldGlow = Color(0x47F2C14E)
    val MatchStar = Color(0xFFDFEFFF)
    val SlideTabOn = Color(0xA605070A)
    val SlideTabOff = Color(0x5905070A)
    val SportCardBg = Color(0xE60C1018)
    val SportCardLine = Color(0x17FFFFFF)
    val SportStatusText = Color(0xFFD5DDE5)

    // 6.1 Sports screen.
    val SportsLiveCard = Color(0xD10A0E16)
    val SportsRow = Color(0xC70A0E16)
    val SportsRowMine = Color(0x59F2C14E)
    val SportsRowLine = Color(0x14FFFFFF)
    val SportsPill = Color(0x8C05070A)
    val SportsNote = Color(0xFF93A0AE)
    val SportsChannel = Color(0xFFAEB9C4)
    val SportsVs = Color(0xFF6F7C89)

    // 6.14 Match day.
    // 6.2 Your week in sport.
    val WeekLeague = Color(0xFFB78CFF)
    val WeekCard = Color(0xD10A0E16)
    val WeekClash = Color(0xFFFF8A3D)
    val WeekClashRing = Color(0x99FF8A3D)
    val WeekClashSoft = Color(0x1FFF8A3D)
    val WeekClashLine = Color(0x73FF8A3D)
    val WeekDayLine = Color(0x1AFFFFFF)
    val WeekEmptyLine = Color(0x24FFFFFF)
    val WeekMuted = Color(0xFF6F7C89)
    val WeekSub = Color(0xFF93A0AE)
    val WeekScrimTop = Color(0xA6040A22)
    val WeekScrimMid = Color(0xD104091E)
    val WeekScrimLow = Color(0xF7040710)

    // League page (LeaguePage.dc.html)
    val LeagueBgTop = Color(0xFF0B0F16)
    val LeagueGlow = Color(0x2EF2C14E)
    val LeagueRow = Color(0x0FFFFFFF)
    val LeagueRowAlt = Color(0x08FFFFFF)
    val LeagueRowText = Color(0xFFD5DDE5)
    val LeagueRank = Color(0xFFC9D2DB)
    val LeagueMine = Color(0x1AF2C14E)
    val LeagueMineLine = Color(0x73F2C14E)
    val LeagueBigLine = Color(0x59F2C14E)
    val LeagueYours = Color(0x2EF2C14E)
    val LeagueFollowLine = Color(0x8CF2C14E)
    val LeagueFollowText = Color(0xFFF2D57A)
    val LeagueKicker = Color(0xFFAEB9C4)
    val LeagueFixture = Color(0xB30A0E16)
    val LeagueFixtureLine = Color(0x14FFFFFF)
    val LeagueEuropa = Color(0xFFFF8A3D)
    /** Not on the board (it shows Champions and Europa League only): conference green, promotion lilac. */
    val LeagueConference = Color(0xFF7FD49B)
    val LeaguePromotion = Color(0xFFB78CFF)
    val LeagueWin = Color(0xFF7FD49B)
    val LeagueDraw = Color(0xFFAEB9C4)
    val LeagueLoss = Color(0xFFFF7A7A)

    // Team page (TeamPage.dc.html); the page's wash comes from the team's own colour.
    val TeamSub = Color(0xFFC6D3E6)
    val TeamFollow = Color(0x29D4AF37)
    val TeamFollowLine = Color(0x8CD4AF37)
    val TeamTile = Color(0x9905070A)
    val TeamCardScrim = Color(0xEB05070A)
    val TeamCardScrimEnd = Color(0x8C05070A)
    val MatchDayGreen = Color(0xFF7FD49B)
    val MatchDayGreenSoft = Color(0x297FD49B)
    val MatchDayGreenLine = Color(0x737FD49B)
    val MatchDayRed = Color(0xFFFF7A6E)
    val MatchDayTrackOff = Color(0xFF3A4654)
    val MatchDayPanel = Color(0xD1080B10)
    val MatchDayRow = Color(0x0FFFFFFF)
    val MatchDayLine = Color(0x14FFFFFF)
    val MatchDayScrim0 = Color(0xEB05070A)
    val MatchDayScrim1 = Color(0xC705070A)
    val MatchDayScrim2 = Color(0xB305070A)

    // Score toast (05-04): near-black glass with a green outline and GOAL badge; full time is drawn in white.
    val ScoreToastBg = Color(0xF00B0F14)
    val ScoreToastGoal = Color(0xFF7FD49B)
    val ScoreToastFullTime = Color(0xFFE8EDF2)
    val ScoreToastBadgeText = Color(0xFF0B0F14)
    val ScoreToastShadow = Color(0x99000000)
    // GOAL takeover (10.6): the team's colour comes from the feed; these are the fixed parts of the board.
    val TakeoverInkDark = Color(0xFF0E1838)
    val TakeoverInkLight = Color(0xFFF2F5F8)
    val TakeoverShade = Color(0xFF05070A)
    val TakeoverCard = Color(0xD105070A)
    val TakeoverCardLine = Color(0x29FFFFFF)
    val TakeoverCardShadow = Color(0x73000000)
    val TakeoverLead = Color(0xFFF2C14E)
    val TakeoverDash = Color(0xFF8FA3BF)
    val TakeoverPill = Color(0xB305070A)
    val TakeoverTrack = Color(0x33FFFFFF)
    val TakeoverMeanwhileBar = Color(0xFF5B8CFF)
    val TakeoverMeanwhileLine = Color(0x1FFFFFFF)
    // Live match strip (10.7) and Match centre (05-05).
    val MatchShadeTop = Color(0x5905070A)
    val MatchShadeBottom = Color(0xD905070A)
    val MatchShadeEnd = Color(0xF505070A)
    val MatchStrip = Color(0xD6080B11)
    val MatchLine = Color(0x1FFFFFFF)
    val MatchTabOn = Color(0xFFF2F5F8)
    val MatchTabOnText = Color(0xFF05070A)
    val MatchTabOff = Color(0x1AFFFFFF)
    val MatchTabOffText = Color(0xFFD5DDE5)
    val MatchHint = Color(0xFF93A0AE)
    val MatchKicker = Color(0xFFAEB9C4)
    val MatchLead = Color(0xFFF2C14E)
    val MatchRow = Color(0x0DFFFFFF)
    val MatchChip = Color(0x0FFFFFFF)
    val MatchJump = Color(0xFF4CC2FF)
    val MatchGoal = Color(0xFF7FD49B)
    val MatchCard = Color(0xFFF2C14E)
    val MatchRed = Color(0xFFFF6B6B)
    val MatchBadgeSub = Color(0xFFAEB9C4)
    val MatchBadgeText = Color(0xFF05070A)
    val MatchPill = Color(0xC705070A)
    val MatchPillSoft = Color(0x9905070A)
    val MatchClock = Color(0xFFC6D3E6)
    val MatchLive = Color(0xFFFF8A3D)
    val MatchAxis = Color(0x2EFFFFFF)
    val MatchFill = Color(0x59F2C14E)
    val MatchMine = Color(0x1AF2C14E)
    val CentrePanel = Color(0xFF0D1117)
    val CentreTabs = Color(0xFF161B22)
    val CentreStatus = Color(0xFFF28C38)
    val CentreFoot = Color(0xFF7D8590)
    val CentreMomentFill = Color(0x297FD49B)

    // Multiview (05-06)
    val MvBg = Color(0xFF05080B)
    val MvTile = Color(0xFF101820)
    val MvChip = Color(0xFF0B0F14)
    val MvChipSoft = Color(0xD10B0F14)
    val MvMuted = Color(0xFF93A1B0)
    val MvSub = Color(0xFFB6C2CE)
    val MvText = Color(0xFFE8EDF2)
    val MvClock = Color(0xFFFF8A3D)
    val MvRing = Color(0xFF4CC2FF)
    val MvAudioText = Color(0xFF0B0F14)
    val MvBar = Color(0xEB0B0F14)
    val MvButton = Color(0xFF1F2A37)
    val MvButtonOn = Color(0xFFE8EDF2)
    val MvButtonOnText = Color(0xFF0B0F14)
    val MvDivider = Color(0xFF26313D)
    val MvScrim = Color(0xCC05080B)
}

object ShashaFocus {
    val RingWidth = Tokens.Focus.RingWidth
    val RingGap = Tokens.Focus.RingOffset
    val RingColor = Tokens.Focus.RingColor
    const val CardScale = 1.04f // Tokens.Focus.CardScale
    val FocusMs = Tokens.Motion.FocusMs
}

object ShashaMotion {
    val PanelMs = Tokens.Motion.PanelMs
    val RailExpandMs = Tokens.Motion.RailExpandMs
    val BackdropFollowMs = Tokens.Motion.BackdropFollowMs
    val BackdropFadeMs = Tokens.Motion.BackdropFadeMs
    val OsdHideMs = Tokens.Motion.OsdHideMs
    val PreviewDebounceMs = Tokens.Motion.PreviewDebounceMs
}
