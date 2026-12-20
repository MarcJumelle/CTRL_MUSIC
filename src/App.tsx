import { useEffect, useMemo, useState } from 'react';
import {
  Play,
  Pause,
  SkipBack,
  SkipForward,
  RotateCw,
  Heart,
  X,
  FolderGit2,
  FileCode2,
  FileText,
  Layers,
  Check,
  Palette,
  Radio,
  BookOpen,
} from 'lucide-react';
import userGuideHtml from '../docs/guide-utilisateur.html?raw';

interface Track {
  videoId: string;
  title: string;
  artist: string;
  style: string;
  ambient: string;
  border: string;
  pill: string;
  durationSec: number;
}

const STYLES = [
  { id: 'metal', label: 'METAL', badge: 'METAL' },
  { id: 'rock', label: 'ROCK', badge: 'ROCK CLASSIQUE' },
  { id: 'jazz', label: 'JAZZ', badge: 'JAZZ' },
  { id: 'electro', label: 'ELECTRO', badge: 'ELECTRO' },
  { id: 'fr', label: 'FR', badge: 'VARIÉTÉ FRANÇAISE' },
] as const;

const THEME_PRESETS = [
  { id: 'ctrl_green', label: 'CTRL VERT', accent: '#38B05A', accentText: '#46C96B' },
  { id: 'crt_amber', label: 'AMBRE CRT', accent: '#E69A19', accentText: '#FBBF24' },
  { id: 'nothing_white', label: 'NOTHING', accent: '#DADADA', accentText: '#F5F5F5' },
  { id: 'matrix_cyan', label: 'CYAN', accent: '#06B6D4', accentText: '#22D3EE' },
  { id: 'crimson_red', label: 'CRAMOISI', accent: '#DC4C58', accentText: '#F87171' },
] as const;

const DOT_DENSITIES = [
  { id: 'compact', label: 'DENSE', cell: 2.6, dotScale: 0.43, barCount: 28 },
  { id: 'normal', label: 'NORMAL', cell: 3.0, dotScale: 0.41, barCount: 22 },
  { id: 'spaced', label: 'AÉRÉ', cell: 3.6, dotScale: 0.37, barCount: 17 },
] as const;

const SOURCES = [
  { id: 'ytm', label: 'YTM' },
  { id: 'spotify', label: 'SPOTIFY' },
  { id: 'deezer', label: 'DEEZER' },
] as const;

type StyleId = (typeof STYLES)[number]['id'];
type ThemeId = (typeof THEME_PRESETS)[number]['id'];
type DensityId = (typeof DOT_DENSITIES)[number]['id'];
type SourceId = (typeof SOURCES)[number]['id'];

const FALLBACK_TRACKS: Record<StyleId, Track[]> = {
  metal: [
    { videoId: 'E0ozmU9cJDg', title: 'Master of Puppets', artist: 'Metallica', style: 'metal', ambient: '#1B1414', border: '#3B2828', pill: '#291E1E', durationSec: 515 },
    { videoId: 'xnKhsTXoKCI', title: 'Painkiller', artist: 'Judas Priest', style: 'metal', ambient: '#151922', border: '#2A3548', pill: '#1F2633', durationSec: 366 },
    { videoId: 'delg2p7_f3w', title: 'Fear of the Dark', artist: 'Iron Maiden', style: 'metal', ambient: '#111A1E', border: '#233842', pill: '#1A282F', durationSec: 438 },
    { videoId: 'CSvFpBOe8eY', title: 'Chop Suey!', artist: 'System Of A Down', style: 'metal', ambient: '#1E1612', border: '#3F2D24', pill: '#2C211B', durationSec: 210 },
  ],
  rock: [
    { videoId: 'fJ9rUzIMcZQ', title: 'Bohemian Rhapsody', artist: 'Queen', style: 'rock', ambient: '#19141C', border: '#362A3E', pill: '#251D2B', durationSec: 355 },
    { videoId: 'QkF3oxziUI4', title: 'Stairway to Heaven', artist: 'Led Zeppelin', style: 'rock', ambient: '#1C1812', border: '#3E3526', pill: '#2B251B', durationSec: 482 },
    { videoId: '1w7OgIMMRc4', title: "Sweet Child O' Mine", artist: "Guns N' Roses", style: 'rock', ambient: '#1E1418', border: '#402933', pill: '#2D1E25', durationSec: 356 },
    { videoId: 'u9Dg-g7t2l4', title: 'Wish You Were Here', artist: 'Pink Floyd', style: 'rock', ambient: '#161616', border: '#313131', pill: '#222222', durationSec: 334 },
  ],
  jazz: [
    { videoId: 'zqNTltOGh5c', title: 'So What', artist: 'Miles Davis', style: 'jazz', ambient: '#121922', border: '#243448', pill: '#1A2431', durationSec: 562 },
    { videoId: 'vmDDOFXSgAs', title: 'Take Five', artist: 'Dave Brubeck', style: 'jazz', ambient: '#1A1713', border: '#3B3227', pill: '#28231C', durationSec: 324 },
    { videoId: '30FTr6G53VU', title: 'Giant Steps', artist: 'John Coltrane', style: 'jazz', ambient: '#111B18', border: '#233B34', pill: '#192924', durationSec: 286 },
    { videoId: 'c5QfXjsoudU', title: 'Autumn Leaves', artist: 'Chet Baker', style: 'jazz', ambient: '#1D1512', border: '#3F2B23', pill: '#2B1F1A', durationSec: 358 },
  ],
  electro: [
    { videoId: 'FGBhQbmPwH8', title: 'One More Time', artist: 'Daft Punk', style: 'electro', ambient: '#141724', border: '#29304B', pill: '#1D2134', durationSec: 320 },
    { videoId: 'gCYcHz2k5x0', title: 'Animals', artist: 'Martin Garrix', style: 'electro', ambient: '#141A16', border: '#27382D', pill: '#1C2620', durationSec: 191 },
    { videoId: 'IcrbM1l_BoI', title: 'Wake Me Up', artist: 'Avicii', style: 'electro', ambient: '#16171C', border: '#2D303C', pill: '#20222A', durationSec: 247 },
    { videoId: 'y6120QOlsfU', title: 'Sandstorm', artist: 'Darude', style: 'electro', ambient: '#1C1911', border: '#3E3622', pill: '#2B2618', durationSec: 225 },
  ],
  fr: [
    { videoId: 'K5KAc5CoCuk', title: 'Dernière Danse', artist: 'Indila', style: 'fr', ambient: '#16141D', border: '#312B42', pill: '#211E2D', durationSec: 214 },
    { videoId: 'oiKj0Z_Xnjc', title: 'Papaoutai', artist: 'Stromae', style: 'fr', ambient: '#111B1A', border: '#243C39', pill: '#1A2927', durationSec: 232 },
    { videoId: 'zYxkezBw82Y', title: 'La Bohème', artist: 'Charles Aznavour', style: 'fr', ambient: '#1D1614', border: '#3F2E29', pill: '#2C211D', durationSec: 246 },
    { videoId: '7-uothzTaaQ', title: "L'Aventurier", artist: 'Indochine', style: 'fr', ambient: '#121820', border: '#263345', pill: '#1A232F', durationSec: 231 },
  ],
};

// Minimal 5×7 dot-matrix glyphs matching DotMatrixRenderer.kt proportions
const DOT_FONT: Record<string, string[]> = {
  A: ['.###.', '#...#', '#...#', '#####', '#...#', '#...#', '#...#'],
  B: ['####.', '#...#', '#...#', '####.', '#...#', '#...#', '####.'],
  C: ['.####', '#....', '#....', '#....', '#....', '#....', '.####'],
  D: ['####.', '#...#', '#...#', '#...#', '#...#', '#...#', '####.'],
  E: ['#####', '#....', '#....', '####.', '#....', '#....', '#####'],
  F: ['#####', '#....', '#....', '####.', '#....', '#....', '#....'],
  G: ['.####', '#....', '#....', '#.###', '#...#', '#...#', '.###.'],
  H: ['#...#', '#...#', '#...#', '#####', '#...#', '#...#', '#...#'],
  I: ['#####', '..#..', '..#..', '..#..', '..#..', '..#..', '#####'],
  J: ['..###', '...#.', '...#.', '...#.', '#..#.', '#..#.', '.##..'],
  K: ['#...#', '#..#.', '#.#..', '##...', '#.#..', '#..#.', '#...#'],
  L: ['#....', '#....', '#....', '#....', '#....', '#....', '#####'],
  M: ['#...#', '##.##', '#.#.#', '#...#', '#...#', '#...#', '#...#'],
  N: ['#...#', '##..#', '#.#.#', '#..##', '#...#', '#...#', '#...#'],
  O: ['.###.', '#...#', '#...#', '#...#', '#...#', '#...#', '.###.'],
  P: ['####.', '#...#', '#...#', '####.', '#....', '#....', '#....'],
  Q: ['.###.', '#...#', '#...#', '#...#', '#.#.#', '#..#.', '.##.#'],
  R: ['####.', '#...#', '#...#', '####.', '#.#..', '#..#.', '#...#'],
  S: ['.####', '#....', '#....', '.###.', '....#', '....#', '####.'],
  T: ['#####', '..#..', '..#..', '..#..', '..#..', '..#..', '..#..'],
  U: ['#...#', '#...#', '#...#', '#...#', '#...#', '#...#', '.###.'],
  V: ['#...#', '#...#', '#...#', '#...#', '.#.#.', '.#.#.', '..#..'],
  W: ['#...#', '#...#', '#...#', '#.#.#', '#.#.#', '##.##', '#...#'],
  X: ['#...#', '#...#', '.#.#.', '..#..', '.#.#.', '#...#', '#...#'],
  Y: ['#...#', '#...#', '.#.#.', '..#..', '..#..', '..#..', '..#..'],
  Z: ['#####', '....#', '...#.', '..#..', '.#...', '#....', '#####'],
  '0': ['.###.', '#..##', '#.#.#', '#.#.#', '##..#', '#...#', '.###.'],
  '1': ['..#..', '.##..', '..#..', '..#..', '..#..', '..#..', '.###.'],
  '2': ['.###.', '#...#', '....#', '..##.', '.#...', '#....', '#####'],
  '3': ['####.', '....#', '....#', '.###.', '....#', '....#', '####.'],
  '4': ['...#.', '..##.', '.#.#.', '#..#.', '#####', '...#.', '...#.'],
  '5': ['#####', '#....', '####.', '....#', '....#', '#...#', '.###.'],
  '6': ['.###.', '#....', '####.', '#...#', '#...#', '#...#', '.###.'],
  '7': ['#####', '....#', '...#.', '..#..', '.#...', '.#...', '.#...'],
  '8': ['.###.', '#...#', '#...#', '.###.', '#...#', '#...#', '.###.'],
  '9': ['.###.', '#...#', '#...#', '.####', '....#', '....#', '.###.'],
  '!': ['..#..', '..#..', '..#..', '..#..', '..#..', '.....', '..#..'],
  "'": ['..#..', '..#..', '.....', '.....', '.....', '.....', '.....'],
  '.': ['.....', '.....', '.....', '.....', '.....', '.....', '..#..'],
  '-': ['.....', '.....', '.....', '#####', '.....', '.....', '.....'],
  ' ': ['.....', '.....', '.....', '.....', '.....', '.....', '.....'],
};

function formatTime(sec: number): string {
  const safe = Math.max(0, Math.floor(sec));
  const m = Math.floor(safe / 60);
  const s = safe % 60;
  return `${m}:${s < 10 ? '0' : ''}${s}`;
}

function DotMatrixTitle({
  text,
  maxChars = 15,
  cell,
  dotScale,
  showOffDots,
}: {
  text: string;
  maxChars?: number;
  cell: number;
  dotScale: number;
  showOffDots: boolean;
}) {
  const normalized = useMemo(() => {
    const clean = text
      .normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .toUpperCase()
      .replace(/[^A-Z0-9 !'.-]/g, '');
    if (clean.length <= maxChars) return clean;
    return clean.slice(0, Math.max(1, maxChars - 1)).trimEnd() + '.';
  }, [text, maxChars]);

  const charGap = cell * 1.1;
  const charW = 5 * cell + charGap;
  const width = Math.max(1, normalized.length * charW - charGap);
  const height = 7 * cell;

  return (
    <svg
      viewBox={`0 0 ${width} ${height}`}
      role="img"
      aria-label={text}
      className="h-[18px] w-auto max-w-full block"
    >
      {normalized.split('').map((ch, charIdx) => {
        const glyph = DOT_FONT[ch] ?? DOT_FONT[' '];
        const xOffset = charIdx * charW;
        return glyph.map((row, r) =>
          row.split('').map((pixel, c) => {
            const on = pixel === '#';
            if (!on && !showOffDots) return null;
            return (
              <circle
                key={`${charIdx}-${r}-${c}`}
                cx={xOffset + c * cell + cell / 2}
                cy={r * cell + cell / 2}
                r={on ? cell * dotScale : cell * (dotScale * 0.68)}
                fill={on ? '#F5F5F5' : 'rgba(255,255,255,0.10)'}
              />
            );
          })
        );
      })}
    </svg>
  );
}

function DotMatrixProgressBar({
  progress,
  dotCount,
  accentColor,
  showOffDots,
}: {
  progress: number;
  dotCount: number;
  accentColor: string;
  showOffDots: boolean;
}) {
  const clamped = Math.max(0, Math.min(1, progress));
  const activeIdx = Math.round(clamped * (dotCount - 1));
  return (
    <div className="flex items-center justify-between flex-1 h-2.5 select-none">
      {Array.from({ length: dotCount }).map((_, idx) => {
        const isHead = idx === activeIdx;
        const isPast = idx < activeIdx;
        return (
          <span
            key={idx}
            className="rounded-full transition-all duration-150"
            style={{
              width: isHead ? 6 : isPast ? 3.5 : 2.8,
              height: isHead ? 6 : isPast ? 3.5 : 2.8,
              backgroundColor:
                isHead || isPast
                  ? accentColor
                  : showOffDots
                  ? 'rgba(255,255,255,0.18)'
                  : 'rgba(255,255,255,0.08)',
              boxShadow: isHead ? `0 0 6px ${accentColor}` : undefined,
            }}
          />
        );
      })}
    </div>
  );
}

const IMPORTED_FILES = [
  'app/build.gradle.kts',
  'app/src/main/AndroidManifest.xml',
  'app/src/main/java/com/ytm/cmdwidget/CtrlMusicTileService.kt',
  'app/src/main/java/com/ytm/cmdwidget/DeezerRecommendationEngine.kt',
  'app/src/main/java/com/ytm/cmdwidget/DotMatrixRenderer.kt',
  'app/src/main/java/com/ytm/cmdwidget/MainActivity.kt',
  'app/src/main/java/com/ytm/cmdwidget/MusicListenerService.kt',
  'app/src/main/java/com/ytm/cmdwidget/MusicRepository.kt',
  'app/src/main/java/com/ytm/cmdwidget/NothingDotRenderer.kt',
  'app/src/main/java/com/ytm/cmdwidget/OnboardingFlow.kt',
  'app/src/main/java/com/ytm/cmdwidget/QrCodeHelper.kt',
  'app/src/main/java/com/ytm/cmdwidget/SecurityUtils.kt',
  'app/src/main/java/com/ytm/cmdwidget/SuggestionsWorker.kt',
  'app/src/main/java/com/ytm/cmdwidget/TrackModels.kt',
  'app/src/main/java/com/ytm/cmdwidget/WidgetConfigStore.kt',
  'app/src/main/java/com/ytm/cmdwidget/YtmGlanceWidget.kt',
  'app/src/main/java/com/ytm/cmdwidget/YtmPlaybackController.kt',
  'app/src/main/res/drawable-nodpi/ic_launcher_fg.png',
  'app/src/main/res/drawable/ic_qs_ctrl_music.xml',
  'app/src/main/res/layout/widget_preview.xml',
  'app/src/main/res/mipmap-xxxhdpi/ic_launcher.png',
  'app/src/main/res/values/colors.xml',
  'app/src/main/res/values/strings.xml',
  'app/src/main/res/values/themes.xml',
  'app/src/main/res/xml/network_security_config.xml',
  'app/src/main/res/xml/ytm_widget_info.xml',
  'app/src/test/java/com/ytm/cmdwidget/SecurityUtilsTest.kt',
  'app/src/test/java/com/ytm/cmdwidget/TrackUtilsTest.kt',
  '.github/workflows/build.yml',
  'build.gradle.kts',
  'gradle.properties',
  'settings.gradle.kts',
  'README.md',
];

export default function App() {
  const [format, setFormat] = useState<'4x2' | '4x3'>('4x3');
  const [activeStyle, setActiveStyle] = useState<StyleId>('metal');
  const [themeId, setThemeId] = useState<ThemeId>('ctrl_green');
  const [densityId, setDensityId] = useState<DensityId>('normal');
  const [sourceId, setSourceId] = useState<SourceId>('ytm');
  const [showOffDots, setShowOffDots] = useState(true);
  const [trackIndex, setTrackIndex] = useState(0);
  const [isPlaying, setIsPlaying] = useState(true);
  const [dynamicTint, setDynamicTint] = useState(true);
  const [likedIds, setLikedIds] = useState<Record<string, boolean>>({});
  const [confirmDislike, setConfirmDislike] = useState(false);
  const [elapsedSec, setElapsedSec] = useState(112);
  const [radioSeed, setRadioSeed] = useState<string | null>(null);
  const [showUserDoc, setShowUserDoc] = useState(false);

  const tracks = FALLBACK_TRACKS[activeStyle];
  const currentTrack = tracks[trackIndex % tracks.length];
  const styleMeta = STYLES.find((s) => s.id === activeStyle) ?? STYLES[0];
  const theme = THEME_PRESETS.find((t) => t.id === themeId) ?? THEME_PRESETS[0];
  const density = DOT_DENSITIES.find((d) => d.id === densityId) ?? DOT_DENSITIES[1];
  const source = SOURCES.find((s) => s.id === sourceId) ?? SOURCES[0];
  const isLiked = Boolean(likedIds[currentTrack.videoId]);

  const surface = dynamicTint ? currentTrack.ambient : '#141414';
  const border = dynamicTint ? currentTrack.border : '#2E2E2E';
  const pill = dynamicTint ? currentTrack.pill : '#202020';

  useEffect(() => {
    if (!isPlaying) return;
    const timer = window.setInterval(() => {
      setElapsedSec((prev) => (prev + 1 >= currentTrack.durationSec ? 0 : prev + 1));
    }, 1000);
    return () => window.clearInterval(timer);
  }, [isPlaying, currentTrack.durationSec]);

  useEffect(() => {
    if (!showUserDoc) return;
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key === 'Escape') setShowUserDoc(false);
    };
    const prevOverflow = document.body.style.overflow;
    document.body.style.overflow = 'hidden';
    window.addEventListener('keydown', onKeyDown);
    return () => {
      document.body.style.overflow = prevOverflow;
      window.removeEventListener('keydown', onKeyDown);
    };
  }, [showUserDoc]);

  const handleSelectStyle = (id: StyleId) => {
    setActiveStyle(id);
    setTrackIndex(0);
    setElapsedSec(42);
    setConfirmDislike(false);
    setRadioSeed(null);
  };

  const handlePrev = () => {
    setTrackIndex((i) => (i - 1 + tracks.length) % tracks.length);
    setElapsedSec(0);
    setConfirmDislike(false);
  };

  const handleNext = () => {
    setTrackIndex((i) => (i + 1) % tracks.length);
    setElapsedSec(0);
    setConfirmDislike(false);
  };

  const handleToggleLike = () => {
    setLikedIds((prev) => ({
      ...prev,
      [currentTrack.videoId]: !prev[currentTrack.videoId],
    }));
  };

  const progress = Math.min(1, elapsedSec / currentTrack.durationSec);
  const activeBadge = radioSeed
    ? `RADIO · ${radioSeed.toUpperCase().slice(0, 12)}`
    : styleMeta.badge;
  const badgeText =
    source.id === 'ytm' ? activeBadge : `${activeBadge} · ${source.label}`;

  return (
    <div className="min-h-screen bg-black text-[#F5F5F5] font-mono selection:bg-white/20 selection:text-white">
      <div className="max-w-3xl mx-auto px-5 py-10 space-y-8">
        {/* Header */}
        <header className="flex flex-col sm:flex-row sm:items-center sm:justify-between gap-4 border-b border-[#2E2E2E] pb-6">
          <div className="flex items-center gap-4">
            <img
              src="/assets/aistudio/1797682205432_2e1ddf44.jpg"
              alt="Icône CTRL_MUSIC"
              className="w-16 h-16 rounded-2xl border border-[#2E2E2E] bg-black object-cover shrink-0"
            />
            <div className="space-y-1">
              <div
                className="flex items-center gap-2 text-xs font-bold tracking-widest uppercase"
                style={{ color: theme.accentText }}
              >
                <FolderGit2 className="w-4 h-4" />
                <span>MarcJumelle/ytm-cmd-widget</span>
              </div>
              <h1 className="text-2xl font-bold tracking-tight">CTRL_MUSIC</h1>
              <p className="text-xs text-[#8A8A8A]">
                Widget Android multi-lecteurs avec thèmes dot-matrix, progression temps réel & QR code
              </p>
            </div>
          </div>
          <div className="flex items-center gap-2 self-start sm:self-center shrink-0">
            <div
              className="inline-flex items-center gap-2 px-3 py-1.5 rounded-md bg-[#141414] border border-[#2E2E2E] text-xs whitespace-nowrap"
              style={{ color: theme.accentText }}
            >
              <Check className="w-3.5 h-3.5" />
              <span>{IMPORTED_FILES.length} fichiers prêts</span>
            </div>
            <button
              type="button"
              onClick={() => setShowUserDoc(true)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md border text-xs font-semibold whitespace-nowrap transition-colors hover:brightness-110 focus-visible:outline-none focus-visible:ring-2"
              style={{
                backgroundColor: theme.accent,
                borderColor: theme.accent,
                color: '#07120A',
              }}
            >
              <BookOpen className="w-3.5 h-3.5" />
              <span>Comment ça marche</span>
            </button>
          </div>
        </header>

        {/* Preview section */}
        <section className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2 text-xs uppercase tracking-widest text-[#8A8A8A]">
              <Layers className="w-3.5 h-3.5" />
              <span>Aperçu interactif</span>
            </div>
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                onClick={() => setDynamicTint((v) => !v)}
                className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md border text-[11px] transition-colors"
                style={
                  dynamicTint
                    ? { backgroundColor: '#1C1C1C', borderColor: theme.accent, color: theme.accentText }
                    : { backgroundColor: '#141414', borderColor: '#2E2E2E', color: '#8A8A8A' }
                }
              >
                <Palette className="w-3 h-3" />
                <span>Teinte ambiante</span>
              </button>
              <div className="inline-flex bg-[#141414] border border-[#2E2E2E] rounded-md p-0.5 text-xs">
                <button
                  type="button"
                  onClick={() => setFormat('4x2')}
                  className="px-3 py-1 rounded transition-colors"
                  style={
                    format === '4x2'
                      ? { backgroundColor: theme.accent, color: '#000', fontWeight: 700 }
                      : { color: '#8A8A8A' }
                  }
                >
                  Compact
                </button>
                <button
                  type="button"
                  onClick={() => setFormat('4x3')}
                  className="px-3 py-1 rounded transition-colors"
                  style={
                    format === '4x3'
                      ? { backgroundColor: theme.accent, color: '#000', fontWeight: 700 }
                      : { color: '#8A8A8A' }
                  }
                >
                  Étendu
                </button>
              </div>
            </div>
          </div>

          {/* Theme / Density / Source Config bar */}
          <div className="bg-[#111111] border border-[#262626] rounded-2xl p-3 space-y-2.5">
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="text-[10px] text-[#8A8A8A] uppercase tracking-wider mr-1">
                Thème
              </span>
              {THEME_PRESETS.map((t) => {
                const active = t.id === themeId;
                return (
                  <button
                    key={t.id}
                    type="button"
                    onClick={() => setThemeId(t.id)}
                    className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md text-[10px] font-bold border transition-colors"
                    style={
                      active
                        ? { backgroundColor: t.accent, borderColor: t.accent, color: '#000' }
                        : { backgroundColor: '#1A1A1A', borderColor: '#2E2E2E', color: '#D4D4D4' }
                    }
                  >
                    <span
                      className="w-2 h-2 rounded-full"
                      style={{ backgroundColor: active ? '#000' : t.accent }}
                    />
                    <span>{t.label}</span>
                  </button>
                );
              })}
            </div>
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex flex-wrap items-center gap-1.5">
                <span className="text-[10px] text-[#8A8A8A] uppercase tracking-wider mr-1">
                  Matrice
                </span>
                {DOT_DENSITIES.map((d) => (
                  <button
                    key={d.id}
                    type="button"
                    onClick={() => setDensityId(d.id)}
                    className="px-2 py-0.5 rounded text-[10px] font-bold transition-colors"
                    style={
                      d.id === densityId
                        ? { backgroundColor: theme.accent, color: '#000' }
                        : { backgroundColor: '#1A1A1A', color: '#9A9A9A' }
                    }
                  >
                    {d.label}
                  </button>
                ))}
                <button
                  type="button"
                  onClick={() => setShowOffDots((v) => !v)}
                  className="px-2 py-0.5 rounded text-[10px] font-bold transition-colors"
                  style={
                    showOffDots
                      ? { backgroundColor: '#242424', color: theme.accentText }
                      : { backgroundColor: '#1A1A1A', color: '#777' }
                  }
                >
                  Points éteints {showOffDots ? 'ON' : 'OFF'}
                </button>
              </div>
              <div className="flex items-center gap-1.5">
                <Radio className="w-3 h-3 text-[#8A8A8A]" />
                {SOURCES.map((s) => (
                  <button
                    key={s.id}
                    type="button"
                    onClick={() => setSourceId(s.id)}
                    className="px-2 py-0.5 rounded text-[10px] font-bold transition-colors"
                    style={
                      s.id === sourceId
                        ? { backgroundColor: theme.accent, color: '#000' }
                        : { backgroundColor: '#1A1A1A', color: '#9A9A9A' }
                    }
                  >
                    {s.label}
                  </button>
                ))}
              </div>
            </div>
          </div>

          {/* Widget Mock matching updated YtmGlanceWidget.kt */}
          <div className="max-w-md mx-auto space-y-2">
            <div
              className="rounded-[22px] p-3 border transition-colors duration-300 space-y-2.5"
              style={{ backgroundColor: surface, borderColor: border }}
            >
              {confirmDislike ? (
                <div
                  className="rounded-[14px] p-3.5 text-center space-y-2.5"
                  style={{ backgroundColor: pill }}
                >
                  <div
                    className="text-[11px] font-bold tracking-wider"
                    style={{ color: theme.accentText }}
                  >
                    [ EXCLURE CE MORCEAU ? ]
                  </div>
                  <div className="text-xs text-[#F5F5F5] truncate">{currentTrack.title}</div>
                  <div className="flex items-center justify-center gap-3 pt-1">
                    <button
                      type="button"
                      onClick={() => setConfirmDislike(false)}
                      className="h-8 px-4 rounded-lg bg-[#262626] text-[11px] text-[#B4B4B4] hover:text-white transition-colors"
                    >
                      ANNULER
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setConfirmDislike(false);
                        handleNext();
                      }}
                      className="h-8 px-4 rounded-lg text-[11px] font-bold text-black transition-opacity hover:opacity-90"
                      style={{ backgroundColor: theme.accent }}
                    >
                      MASQUER
                    </button>
                  </div>
                </div>
              ) : (
                <>
                  {format === '4x3' && (
                    <div className="flex items-center justify-between gap-2">
                      <span
                        className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-[10px] font-bold tracking-wider"
                        style={{ backgroundColor: pill, color: theme.accentText }}
                      >
                        <span>{isPlaying ? '●' : '○'}</span>
                        <span>{badgeText}</span>
                      </span>
                      <div className="flex items-center gap-1.5">
                        <button
                          type="button"
                          onClick={() =>
                            setRadioSeed((prev) => (prev ? null : currentTrack.artist))
                          }
                          aria-label="Radio similaire"
                          title="Radio similaire autour de ce morceau"
                          className="w-9 h-7 rounded-lg flex items-center justify-center text-sm font-bold transition-colors"
                          style={
                            radioSeed
                              ? { backgroundColor: theme.accent, color: '#000' }
                              : { backgroundColor: pill, color: theme.accentText }
                          }
                        >
                          ≈
                        </button>
                        <button
                          type="button"
                          onClick={handleToggleLike}
                          aria-label="Aimer"
                          className="w-9 h-7 rounded-lg flex items-center justify-center transition-colors"
                          style={{ backgroundColor: pill }}
                        >
                          <Heart
                            className="w-3.5 h-3.5"
                            style={{
                              color: isLiked ? theme.accentText : '#B4B4B4',
                              fill: isLiked ? theme.accentText : 'none',
                            }}
                          />
                        </button>
                        <button
                          type="button"
                          onClick={() => setConfirmDislike(true)}
                          aria-label="Exclure"
                          className="w-9 h-7 rounded-lg flex items-center justify-center text-[#B4B4B4] hover:text-[#F5F5F5] transition-colors"
                          style={{ backgroundColor: pill }}
                        >
                          <X className="w-3.5 h-3.5" />
                        </button>
                      </div>
                    </div>
                  )}

                  <div className="flex items-center gap-3">
                    <div
                      className="rounded-[13px] p-[1px] shrink-0 transition-colors"
                      style={{
                        backgroundColor: isPlaying ? theme.accent : border,
                      }}
                    >
                      <img
                        src={`https://i.ytimg.com/vi/${currentTrack.videoId}/mqdefault.jpg`}
                        alt={`${currentTrack.title} — ${currentTrack.artist}`}
                        className={`${
                          format === '4x2' ? 'w-[58px] h-[58px]' : 'w-[68px] h-[68px]'
                        } rounded-[12px] object-cover bg-[#0A0A0A] block`}
                      />
                    </div>
                    <div className="min-w-0 flex-1 space-y-1">
                      <DotMatrixTitle
                        text={currentTrack.title}
                        maxChars={format === '4x2' ? 14 : 16}
                        cell={density.cell}
                        dotScale={density.dotScale}
                        showOffDots={showOffDots}
                      />
                      <div className="text-[11px] text-[#B4B4B4] truncate">
                        {currentTrack.artist}
                      </div>
                      <div className="flex items-center gap-2 pt-0.5">
                        <DotMatrixProgressBar
                          progress={progress}
                          dotCount={format === '4x2' ? Math.max(12, density.barCount - 5) : density.barCount}
                          accentColor={theme.accentText}
                          showOffDots={showOffDots}
                        />
                        <span className="text-[8px] text-[#B4B4B4] tabular-nums shrink-0">
                          {formatTime(elapsedSec)}/{formatTime(currentTrack.durationSec)}
                        </span>
                      </div>
                      <div className="flex items-center gap-1.5 pt-1">
                        <button
                          type="button"
                          onClick={handlePrev}
                          aria-label="Précédent"
                          className="flex-1 h-8 rounded-[9px] text-[#F5F5F5] flex items-center justify-center hover:brightness-125 transition"
                          style={{ backgroundColor: pill }}
                        >
                          <SkipBack className="w-3.5 h-3.5" />
                        </button>
                        <button
                          type="button"
                          onClick={() => setIsPlaying((p) => !p)}
                          aria-label={isPlaying ? 'Pause' : 'Lecture'}
                          className="flex-1 h-8 rounded-[9px] text-black font-bold text-[10px] hover:opacity-90 flex items-center justify-center gap-1 transition-opacity"
                          style={{ backgroundColor: theme.accent }}
                        >
                          {isPlaying ? (
                            <>
                              <Pause className="w-3 h-3 fill-current" />
                              {format === '4x3' && <span>PAUSE</span>}
                            </>
                          ) : (
                            <>
                              <Play className="w-3 h-3 fill-current" />
                              {format === '4x3' && <span>PLAY</span>}
                            </>
                          )}
                        </button>
                        <button
                          type="button"
                          onClick={handleNext}
                          aria-label="Suivant"
                          className="flex-1 h-8 rounded-[9px] text-[#F5F5F5] flex items-center justify-center hover:brightness-125 transition"
                          style={{ backgroundColor: pill }}
                        >
                          <SkipForward className="w-3.5 h-3.5" />
                        </button>
                        {format === '4x2' ? (
                          <>
                            <button
                              type="button"
                              onClick={handleToggleLike}
                              aria-label="Aimer"
                              className="flex-1 h-8 rounded-[9px] flex items-center justify-center hover:brightness-125 transition"
                              style={{ backgroundColor: pill }}
                            >
                              <Heart
                                className="w-3.5 h-3.5"
                                style={{
                                  color: isLiked ? theme.accentText : '#B4B4B4',
                                  fill: isLiked ? theme.accentText : 'none',
                                }}
                              />
                            </button>
                            <button
                              type="button"
                              onClick={() => setConfirmDislike(true)}
                              aria-label="Exclure"
                              className="flex-1 h-8 rounded-[9px] flex items-center justify-center text-[#B4B4B4] hover:brightness-125 transition"
                              style={{ backgroundColor: pill }}
                            >
                              <X className="w-3.5 h-3.5" />
                            </button>
                          </>
                        ) : (
                          <button
                            type="button"
                            onClick={handleNext}
                            aria-label="Rafraîchir"
                            className="flex-1 h-8 rounded-[9px] flex items-center justify-center hover:brightness-125 transition"
                            style={{ backgroundColor: pill, color: theme.accentText }}
                          >
                            <RotateCw className="w-3.5 h-3.5" />
                          </button>
                        )}
                      </div>
                    </div>
                  </div>
                </>
              )}

              {format === '4x2' && (
                <div className="grid grid-cols-5 gap-1 pt-0.5">
                  {STYLES.map((s) => (
                    <button
                      key={s.id}
                      type="button"
                      onClick={() => handleSelectStyle(s.id)}
                      className="h-[30px] rounded-[9px] text-[9px] font-bold tracking-wider transition-colors"
                      style={
                        s.id === activeStyle
                          ? { backgroundColor: theme.accent, color: '#000' }
                          : { backgroundColor: pill, color: '#B4B4B4' }
                      }
                    >
                      {s.label}
                    </button>
                  ))}
                </div>
              )}
            </div>

            {format === '4x3' && (
              <div
                className="rounded-[22px] p-3 border transition-colors duration-300 space-y-2.5"
                style={{ backgroundColor: surface, borderColor: border }}
              >
                <div className="grid grid-cols-5 gap-1">
                  {STYLES.map((s) => (
                    <button
                      key={s.id}
                      type="button"
                      onClick={() => handleSelectStyle(s.id)}
                      className="h-8 rounded-[9px] text-[9px] font-bold tracking-wider transition-colors"
                      style={
                        s.id === activeStyle
                          ? { backgroundColor: theme.accent, color: '#000' }
                          : { backgroundColor: pill, color: '#B4B4B4' }
                      }
                    >
                      {s.label}
                    </button>
                  ))}
                </div>
                <div className="grid grid-cols-4 gap-2">
                  {tracks.map((track, idx) => (
                    <button
                      key={track.videoId}
                      type="button"
                      onClick={() => {
                        setTrackIndex(idx);
                        setElapsedSec(0);
                        setIsPlaying(true);
                        setConfirmDislike(false);
                      }}
                      title={`${track.title} — ${track.artist}`}
                      className="text-left space-y-1 group"
                    >
                      <div
                        className="rounded-[13px] p-[1px] transition-colors"
                        style={{
                          backgroundColor: idx === trackIndex ? theme.accent : border,
                        }}
                      >
                        <img
                          src={`https://i.ytimg.com/vi/${track.videoId}/mqdefault.jpg`}
                          alt={track.title}
                          className="w-full aspect-square rounded-[12px] object-cover bg-[#1D1D1D] block group-hover:brightness-110 transition"
                        />
                      </div>
                      <div className="text-[9px] font-bold text-[#F5F5F5] truncate text-center">
                        {track.title}
                      </div>
                      <div className="text-[8px] text-[#B4B4B4] truncate text-center">
                        {track.artist}
                      </div>
                    </button>
                  ))}
                </div>
              </div>
            )}
          </div>
        </section>

        {/* Imported repo files */}
        <section className="space-y-3 border-t border-[#2E2E2E] pt-6">
          <div className="text-xs uppercase tracking-widest text-[#8A8A8A]">
            Arborescence Android
          </div>
          <div className="bg-[#141414] border border-[#2E2E2E] rounded-xl divide-y divide-[#2E2E2E]/60 max-h-64 overflow-y-auto">
            {IMPORTED_FILES.map((file) => {
              const isCode = file.endsWith('.kt') || file.endsWith('.kts');
              const Icon = isCode ? FileCode2 : FileText;
              return (
                <div
                  key={file}
                  className="flex items-center gap-2.5 px-3.5 py-2 text-xs text-[#F5F5F5]/90"
                >
                  <Icon
                    className="w-3.5 h-3.5 shrink-0"
                    style={{ color: isCode ? theme.accent : '#8A8A8A' }}
                  />
                  <span className="truncate">{file}</span>
                </div>
              );
            })}
          </div>
        </section>
      </div>

      {showUserDoc && (
        <div
          role="dialog"
          aria-modal="true"
          aria-label="Comment ça marche"
          className="fixed inset-0 z-50 flex flex-col bg-black/95"
        >
          <div className="flex items-center justify-between gap-4 px-5 py-3 border-b border-[#2E2E2E] bg-[#0C0E10] shrink-0">
            <div className="flex items-center gap-2.5 min-w-0">
              <BookOpen className="w-4 h-4 shrink-0" style={{ color: theme.accentText }} />
              <span className="text-sm font-semibold truncate">Comment ça marche</span>
            </div>
            <button
              type="button"
              onClick={() => setShowUserDoc(false)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-md bg-[#141414] border border-[#2E2E2E] text-xs text-[#F5F5F5] hover:border-[#4A4A4A] transition-colors whitespace-nowrap shrink-0"
            >
              <X className="w-3.5 h-3.5" />
              <span>Fermer</span>
            </button>
          </div>
          <iframe
            srcDoc={userGuideHtml}
            sandbox="allow-scripts"
            title="Comment ça marche — CTRL_MUSIC"
            className="w-full flex-1 border-0 bg-[#0C0E10]"
          />
        </div>
      )}
    </div>
  );
}
