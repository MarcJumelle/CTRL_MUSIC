import { useMemo, useState } from 'react';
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
} from 'lucide-react';

interface Track {
  videoId: string;
  title: string;
  artist: string;
  style: string;
  ambient: string;
  border: string;
  pill: string;
}

const STYLES = [
  { id: 'metal', label: 'METAL', badge: 'METAL' },
  { id: 'rock', label: 'ROCK', badge: 'ROCK CLASSIQUE' },
  { id: 'jazz', label: 'JAZZ', badge: 'JAZZ' },
  { id: 'electro', label: 'ELECTRO', badge: 'ELECTRO' },
  { id: 'fr', label: 'FR', badge: 'VARIÉTÉ FRANÇAISE' },
] as const;

type StyleId = (typeof STYLES)[number]['id'];

const FALLBACK_TRACKS: Record<StyleId, Track[]> = {
  metal: [
    { videoId: 'E0ozmU9cJDg', title: 'Master of Puppets', artist: 'Metallica', style: 'metal', ambient: '#1B1414', border: '#3B2828', pill: '#291E1E' },
    { videoId: 'xnKhsTXoKCI', title: 'Painkiller', artist: 'Judas Priest', style: 'metal', ambient: '#151922', border: '#2A3548', pill: '#1F2633' },
    { videoId: 'delg2p7_f3w', title: 'Fear of the Dark', artist: 'Iron Maiden', style: 'metal', ambient: '#111A1E', border: '#233842', pill: '#1A282F' },
    { videoId: 'CSvFpBOe8eY', title: 'Chop Suey!', artist: 'System Of A Down', style: 'metal', ambient: '#1E1612', border: '#3F2D24', pill: '#2C211B' },
  ],
  rock: [
    { videoId: 'fJ9rUzIMcZQ', title: 'Bohemian Rhapsody', artist: 'Queen', style: 'rock', ambient: '#19141C', border: '#362A3E', pill: '#251D2B' },
    { videoId: 'QkF3oxziUI4', title: 'Stairway to Heaven', artist: 'Led Zeppelin', style: 'rock', ambient: '#1C1812', border: '#3E3526', pill: '#2B251B' },
    { videoId: '1w7OgIMMRc4', title: "Sweet Child O' Mine", artist: "Guns N' Roses", style: 'rock', ambient: '#1E1418', border: '#402933', pill: '#2D1E25' },
    { videoId: 'u9Dg-g7t2l4', title: 'Wish You Were Here', artist: 'Pink Floyd', style: 'rock', ambient: '#161616', border: '#313131', pill: '#222222' },
  ],
  jazz: [
    { videoId: 'zqNTltOGh5c', title: 'So What', artist: 'Miles Davis', style: 'jazz', ambient: '#121922', border: '#243448', pill: '#1A2431' },
    { videoId: 'vmDDOFXSgAs', title: 'Take Five', artist: 'Dave Brubeck', style: 'jazz', ambient: '#1A1713', border: '#3B3227', pill: '#28231C' },
    { videoId: '30FTr6G53VU', title: 'Giant Steps', artist: 'John Coltrane', style: 'jazz', ambient: '#111B18', border: '#233B34', pill: '#192924' },
    { videoId: 'c5QfXjsoudU', title: 'Autumn Leaves', artist: 'Chet Baker', style: 'jazz', ambient: '#1D1512', border: '#3F2B23', pill: '#2B1F1A' },
  ],
  electro: [
    { videoId: 'FGBhQbmPwH8', title: 'One More Time', artist: 'Daft Punk', style: 'electro', ambient: '#141724', border: '#29304B', pill: '#1D2134' },
    { videoId: 'gCYcHz2k5x0', title: 'Animals', artist: 'Martin Garrix', style: 'electro', ambient: '#141A16', border: '#27382D', pill: '#1C2620' },
    { videoId: 'IcrbM1l_BoI', title: 'Wake Me Up', artist: 'Avicii', style: 'electro', ambient: '#16171C', border: '#2D303C', pill: '#20222A' },
    { videoId: 'y6120QOlsfU', title: 'Sandstorm', artist: 'Darude', style: 'electro', ambient: '#1C1911', border: '#3E3622', pill: '#2B2618' },
  ],
  fr: [
    { videoId: 'K5KAc5CoCuk', title: 'Dernière Danse', artist: 'Indila', style: 'fr', ambient: '#16141D', border: '#312B42', pill: '#211E2D' },
    { videoId: 'oiKj0Z_Xnjc', title: 'Papaoutai', artist: 'Stromae', style: 'fr', ambient: '#111B1A', border: '#243C39', pill: '#1A2927' },
    { videoId: 'zYxkezBw82Y', title: 'La Bohème', artist: 'Charles Aznavour', style: 'fr', ambient: '#1D1614', border: '#3F2E29', pill: '#2C211D' },
    { videoId: '7-uothzTaaQ', title: "L'Aventurier", artist: 'Indochine', style: 'fr', ambient: '#121820', border: '#263345', pill: '#1A232F' },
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

function DotMatrixTitle({ text, maxChars = 15 }: { text: string; maxChars?: number }) {
  const normalized = useMemo(() => {
    const clean = text
      .normalize('NFD')
      .replace(/[\u0300-\u036f]/g, '')
      .toUpperCase()
      .replace(/[^A-Z0-9 !'.-]/g, '');
    if (clean.length <= maxChars) return clean;
    return clean.slice(0, Math.max(1, maxChars - 1)).trimEnd() + '.';
  }, [text, maxChars]);

  const cell = 3;
  const charW = 5 * cell + 3;
  const width = Math.max(1, normalized.length * charW - 3);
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
            return (
              <circle
                key={`${charIdx}-${r}-${c}`}
                cx={xOffset + c * cell + cell / 2}
                cy={r * cell + cell / 2}
                r={on ? cell * 0.42 : cell * 0.28}
                fill={on ? '#F5F5F5' : 'rgba(255,255,255,0.10)'}
              />
            );
          })
        );
      })}
    </svg>
  );
}

const IMPORTED_FILES = [
  'app/build.gradle.kts',
  'app/src/main/AndroidManifest.xml',
  'app/src/main/java/com/ytm/cmdwidget/DeezerRecommendationEngine.kt',
  'app/src/main/java/com/ytm/cmdwidget/DotMatrixRenderer.kt',
  'app/src/main/java/com/ytm/cmdwidget/MainActivity.kt',
  'app/src/main/java/com/ytm/cmdwidget/MusicListenerService.kt',
  'app/src/main/java/com/ytm/cmdwidget/MusicRepository.kt',
  'app/src/main/java/com/ytm/cmdwidget/NothingDotRenderer.kt',
  'app/src/main/java/com/ytm/cmdwidget/OnboardingFlow.kt',
  'app/src/main/java/com/ytm/cmdwidget/SecurityUtils.kt',
  'app/src/main/java/com/ytm/cmdwidget/SuggestionsWorker.kt',
  'app/src/main/java/com/ytm/cmdwidget/TrackModels.kt',
  'app/src/main/java/com/ytm/cmdwidget/WidgetConfigStore.kt',
  'app/src/main/java/com/ytm/cmdwidget/YtmGlanceWidget.kt',
  'app/src/main/java/com/ytm/cmdwidget/YtmPlaybackController.kt',
  'app/src/main/res/drawable-nodpi/ic_launcher_fg.png',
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
  const [trackIndex, setTrackIndex] = useState(0);
  const [isPlaying, setIsPlaying] = useState(true);
  const [dynamicTint, setDynamicTint] = useState(true);
  const [likedIds, setLikedIds] = useState<Record<string, boolean>>({});
  const [confirmDislike, setConfirmDislike] = useState(false);

  const tracks = FALLBACK_TRACKS[activeStyle];
  const currentTrack = tracks[trackIndex % tracks.length];
  const styleMeta = STYLES.find((s) => s.id === activeStyle) ?? STYLES[0];
  const isLiked = Boolean(likedIds[currentTrack.videoId]);

  const surface = dynamicTint ? currentTrack.ambient : '#141414';
  const border = dynamicTint ? currentTrack.border : '#2E2E2E';
  const pill = dynamicTint ? currentTrack.pill : '#202020';

  const handleSelectStyle = (id: StyleId) => {
    setActiveStyle(id);
    setTrackIndex(0);
    setConfirmDislike(false);
  };

  const handlePrev = () => {
    setTrackIndex((i) => (i - 1 + tracks.length) % tracks.length);
    setConfirmDislike(false);
  };

  const handleNext = () => {
    setTrackIndex((i) => (i + 1) % tracks.length);
    setConfirmDislike(false);
  };

  const handleToggleLike = () => {
    setLikedIds((prev) => ({
      ...prev,
      [currentTrack.videoId]: !prev[currentTrack.videoId],
    }));
  };

  return (
    <div className="min-h-screen bg-black text-[#F5F5F5] font-mono selection:bg-[#38B05A]/30 selection:text-white">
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
              <div className="flex items-center gap-2 text-[#38B05A] text-xs font-bold tracking-widest uppercase">
                <FolderGit2 className="w-4 h-4" />
                <span>MarcJumelle/ytm-cmd-widget</span>
              </div>
              <h1 className="text-2xl font-bold tracking-tight">CTRL_MUSIC</h1>
              <p className="text-xs text-[#8A8A8A]">
                Widget Android Kotlin / Jetpack Glance à matrice de points circulaires
              </p>
            </div>
          </div>
          <div className="inline-flex items-center gap-2 px-3 py-1.5 rounded-md bg-[#141414] border border-[#2E2E2E] text-xs text-[#38B05A] self-start">
            <Check className="w-3.5 h-3.5" />
            <span>{IMPORTED_FILES.length} fichiers prêts</span>
          </div>
        </header>

        {/* Preview section */}
        <section className="space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-2 text-xs uppercase tracking-widest text-[#8A8A8A]">
              <Layers className="w-3.5 h-3.5" />
              <span>Aperçu interactif</span>
            </div>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => setDynamicTint((v) => !v)}
                className={`inline-flex items-center gap-1.5 px-2.5 py-1 rounded-md border text-[11px] transition-colors ${
                  dynamicTint
                    ? 'bg-[#18291E] border-[#38B05A]/70 text-[#46C96B]'
                    : 'bg-[#141414] border-[#2E2E2E] text-[#8A8A8A] hover:text-[#F5F5F5]'
                }`}
              >
                <Palette className="w-3 h-3" />
                <span>Teinte ambiante</span>
              </button>
              <div className="inline-flex bg-[#141414] border border-[#2E2E2E] rounded-md p-0.5 text-xs">
                <button
                  type="button"
                  onClick={() => setFormat('4x2')}
                  className={`px-3 py-1 rounded transition-colors ${
                    format === '4x2'
                      ? 'bg-[#38B05A] text-black font-bold'
                      : 'text-[#8A8A8A] hover:text-[#F5F5F5]'
                  }`}
                >
                  Compact
                </button>
                <button
                  type="button"
                  onClick={() => setFormat('4x3')}
                  className={`px-3 py-1 rounded transition-colors ${
                    format === '4x3'
                      ? 'bg-[#38B05A] text-black font-bold'
                      : 'text-[#8A8A8A] hover:text-[#F5F5F5]'
                  }`}
                >
                  Étendu
                </button>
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
                  <div className="text-[11px] font-bold text-[#46C96B] tracking-wider">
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
                      className="h-8 px-4 rounded-lg bg-[#38B05A] text-[11px] font-bold text-black hover:bg-[#46C96B] transition-colors"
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
                        className="inline-flex items-center gap-1.5 px-2.5 py-1 rounded-lg text-[10px] font-bold tracking-wider text-[#46C96B]"
                        style={{ backgroundColor: pill }}
                      >
                        <span>{isPlaying ? '●' : '○'}</span>
                        <span>{styleMeta.badge}</span>
                      </span>
                      <div className="flex items-center gap-1.5">
                        <button
                          type="button"
                          onClick={handleToggleLike}
                          aria-label="Aimer"
                          className="w-10 h-7 rounded-lg flex items-center justify-center transition-colors"
                          style={{ backgroundColor: pill }}
                        >
                          <Heart
                            className={`w-3.5 h-3.5 ${
                              isLiked ? 'text-[#46C96B] fill-[#46C96B]' : 'text-[#B4B4B4]'
                            }`}
                          />
                        </button>
                        <button
                          type="button"
                          onClick={() => setConfirmDislike(true)}
                          aria-label="Exclure"
                          className="w-10 h-7 rounded-lg flex items-center justify-center text-[#B4B4B4] hover:text-[#F5F5F5] transition-colors"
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
                        backgroundColor: isPlaying ? '#38B05A' : border,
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
                      />
                      <div className="text-[11px] text-[#B4B4B4] truncate">
                        {currentTrack.artist}
                      </div>
                      {format === '4x3' && (
                        <div className="text-[9px] text-[#46C96B] tracking-[0.18em] truncate select-none opacity-80">
                          ····························
                        </div>
                      )}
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
                          className="flex-1 h-8 rounded-[9px] bg-[#38B05A] text-black font-bold text-[10px] hover:bg-[#46C96B] flex items-center justify-center gap-1 transition-colors"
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
                                className={`w-3.5 h-3.5 ${
                                  isLiked ? 'text-[#46C96B] fill-[#46C96B]' : 'text-[#B4B4B4]'
                                }`}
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
                            className="flex-1 h-8 rounded-[9px] text-[#46C96B] flex items-center justify-center hover:brightness-125 transition"
                            style={{ backgroundColor: pill }}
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
                      className={`h-[30px] rounded-[9px] text-[9px] font-bold tracking-wider transition-colors ${
                        s.id === activeStyle ? 'bg-[#38B05A] text-black' : 'text-[#B4B4B4] hover:text-white'
                      }`}
                      style={s.id === activeStyle ? undefined : { backgroundColor: pill }}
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
                      className={`h-8 rounded-[9px] text-[9px] font-bold tracking-wider transition-colors ${
                        s.id === activeStyle ? 'bg-[#38B05A] text-black' : 'text-[#B4B4B4] hover:text-white'
                      }`}
                      style={s.id === activeStyle ? undefined : { backgroundColor: pill }}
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
                        setIsPlaying(true);
                        setConfirmDislike(false);
                      }}
                      title={`${track.title} — ${track.artist}`}
                      className="text-left space-y-1 group"
                    >
                      <div
                        className="rounded-[13px] p-[1px] transition-colors"
                        style={{
                          backgroundColor: idx === trackIndex ? '#38B05A' : border,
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
                  <Icon className={`w-3.5 h-3.5 shrink-0 ${isCode ? 'text-[#38B05A]' : 'text-[#8A8A8A]'}`} />
                  <span className="truncate">{file}</span>
                </div>
              );
            })}
          </div>
        </section>
      </div>
    </div>
  );
}
