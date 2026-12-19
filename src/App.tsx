import { useState } from 'react';
import {
  Play,
  Pause,
  SkipBack,
  SkipForward,
  FolderGit2,
  FileCode2,
  FileText,
  Layers,
  Check,
} from 'lucide-react';

interface Track {
  videoId: string;
  title: string;
  artist: string;
  style: string;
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
    { videoId: 'E0ozmU9cJDg', title: 'Master of Puppets', artist: 'Metallica', style: 'metal' },
    { videoId: 'xnKhsTXoKCI', title: 'Painkiller', artist: 'Judas Priest', style: 'metal' },
    { videoId: 'delg2p7_f3w', title: 'Fear of the Dark', artist: 'Iron Maiden', style: 'metal' },
    { videoId: 'CSvFpBOe8eY', title: 'Chop Suey!', artist: 'System Of A Down', style: 'metal' },
  ],
  rock: [
    { videoId: 'fJ9rUzIMcZQ', title: 'Bohemian Rhapsody', artist: 'Queen', style: 'rock' },
    { videoId: 'QkF3oxziUI4', title: 'Stairway to Heaven', artist: 'Led Zeppelin', style: 'rock' },
    { videoId: '1w7OgIMMRc4', title: "Sweet Child O' Mine", artist: "Guns N' Roses", style: 'rock' },
    { videoId: 'u9Dg-g7t2l4', title: 'Wish You Were Here', artist: 'Pink Floyd', style: 'rock' },
  ],
  jazz: [
    { videoId: 'zqNTltOGh5c', title: 'So What', artist: 'Miles Davis', style: 'jazz' },
    { videoId: 'vmDDOFXSgAs', title: 'Take Five', artist: 'Dave Brubeck', style: 'jazz' },
    { videoId: '30FTr6G53VU', title: 'Giant Steps', artist: 'John Coltrane', style: 'jazz' },
    { videoId: 'c5QfXjsoudU', title: 'Autumn Leaves', artist: 'Chet Baker', style: 'jazz' },
  ],
  electro: [
    { videoId: 'FGBhQbmPwH8', title: 'One More Time', artist: 'Daft Punk', style: 'electro' },
    { videoId: 'gCYcHz2k5x0', title: 'Animals', artist: 'Martin Garrix', style: 'electro' },
    { videoId: 'IcrbM1l_BoI', title: 'Wake Me Up', artist: 'Avicii', style: 'electro' },
    { videoId: 'y6120QOlsfU', title: 'Sandstorm', artist: 'Darude', style: 'electro' },
  ],
  fr: [
    { videoId: 'K5KAc5CoCuk', title: 'Dernière Danse', artist: 'Indila', style: 'fr' },
    { videoId: 'oiKj0Z_Xnjc', title: 'Papaoutai', artist: 'Stromae', style: 'fr' },
    { videoId: 'zYxkezBw82Y', title: 'La Bohème', artist: 'Charles Aznavour', style: 'fr' },
    { videoId: '7-uothzTaaQ', title: "L'Aventurier", artist: 'Indochine', style: 'fr' },
  ],
};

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

  const tracks = FALLBACK_TRACKS[activeStyle];
  const currentTrack = tracks[trackIndex % tracks.length];
  const styleMeta = STYLES.find((s) => s.id === activeStyle) ?? STYLES[0];

  const handleSelectStyle = (id: StyleId) => {
    setActiveStyle(id);
    setTrackIndex(0);
  };

  const handlePrev = () => {
    setTrackIndex((i) => (i - 1 + tracks.length) % tracks.length);
  };

  const handleNext = () => {
    setTrackIndex((i) => (i + 1) % tracks.length);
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
                Sources Android Kotlin / Jetpack Glance renommées, sécurisées et prêtes à compiler
              </p>
            </div>
          </div>
          <div className="inline-flex items-center gap-2 px-3 py-1.5 rounded-md bg-[#141414] border border-[#2E2E2E] text-xs text-[#38B05A] self-start">
            <Check className="w-3.5 h-3.5" />
            <span>{IMPORTED_FILES.length} fichiers clés prêts</span>
          </div>
        </header>

        {/* Preview section */}
        <section className="space-y-4">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2 text-xs uppercase tracking-widest text-[#8A8A8A]">
              <Layers className="w-3.5 h-3.5" />
              <span>Aperçu du widget</span>
            </div>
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
                4×2 compact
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
                4×3 complet
              </button>
            </div>
          </div>

          {/* Widget Mock matching colors.xml & widget_preview.xml */}
          <div className="max-w-md mx-auto space-y-2">
            {/* Bloc 1 : Lecteur */}
            <div className="bg-[#141414] border border-[#2E2E2E] rounded-2xl p-4 space-y-3">
              <div className="flex items-center justify-between">
                <span className="inline-flex items-center gap-1.5 px-2 py-0.5 rounded bg-[#1D1D1D] text-[#38B05A] text-[10px] font-bold tracking-wider">
                  <span>●</span>
                  <span>{styleMeta.badge}</span>
                </span>
                <span className="text-[10px] text-[#8A8A8A] tracking-wider uppercase">
                  {format === '4x2' ? 'COMPACT' : 'COMPLET'}
                </span>
              </div>

              <div className="flex items-center gap-4">
                <img
                  src={`https://i.ytimg.com/vi/${currentTrack.videoId}/mqdefault.jpg`}
                  alt={`${currentTrack.title} — ${currentTrack.artist}`}
                  className="w-16 h-16 rounded-xl object-cover border border-[#2E2E2E] bg-[#1D1D1D] shrink-0"
                />
                <div className="min-w-0 flex-1 space-y-2">
                  <div>
                    <div className="text-sm font-bold tracking-wide truncate uppercase text-[#F5F5F5]">
                      {currentTrack.title}
                    </div>
                    <div className="text-xs text-[#8A8A8A] truncate">
                      {currentTrack.artist}
                    </div>
                  </div>
                  <div className="flex items-center gap-2">
                    <button
                      type="button"
                      onClick={handlePrev}
                      aria-label="Précédent"
                      className="h-7 px-3 rounded-lg bg-[#1D1D1D] border border-[#2E2E2E] text-[#F5F5F5] hover:border-[#38B05A]/60 flex items-center justify-center transition-colors"
                    >
                      <SkipBack className="w-3.5 h-3.5" />
                    </button>
                    <button
                      type="button"
                      onClick={() => setIsPlaying((p) => !p)}
                      aria-label={isPlaying ? 'Pause' : 'Lecture'}
                      className="h-7 px-4 rounded-lg bg-[#38B05A] text-black hover:bg-[#44c469] flex items-center justify-center transition-colors"
                    >
                      {isPlaying ? (
                        <Pause className="w-3.5 h-3.5 fill-current" />
                      ) : (
                        <Play className="w-3.5 h-3.5 fill-current" />
                      )}
                    </button>
                    <button
                      type="button"
                      onClick={handleNext}
                      aria-label="Suivant"
                      className="h-7 px-3 rounded-lg bg-[#1D1D1D] border border-[#2E2E2E] text-[#F5F5F5] hover:border-[#38B05A]/60 flex items-center justify-center transition-colors"
                    >
                      <SkipForward className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
              </div>

              {format === '4x2' && (
                <div className="grid grid-cols-5 gap-1 pt-1">
                  {STYLES.map((s) => (
                    <button
                      key={s.id}
                      type="button"
                      onClick={() => handleSelectStyle(s.id)}
                      className={`py-1 rounded text-[10px] font-bold tracking-wider transition-colors ${
                        s.id === activeStyle
                          ? 'bg-[#38B05A] text-black'
                          : 'bg-[#1D1D1D] text-[#8A8A8A] border border-[#2E2E2E] hover:text-[#F5F5F5]'
                      }`}
                    >
                      {s.label}
                    </button>
                  ))}
                </div>
              )}
            </div>

            {/* Bloc 2 : Styles & pochettes (4x3 uniquement) */}
            {format === '4x3' && (
              <div className="bg-[#141414] border border-[#2E2E2E] rounded-2xl p-4 space-y-3">
                <div className="grid grid-cols-5 gap-1.5">
                  {STYLES.map((s) => (
                    <button
                      key={s.id}
                      type="button"
                      onClick={() => handleSelectStyle(s.id)}
                      className={`py-1 rounded-md text-[10px] font-bold tracking-wider transition-colors ${
                        s.id === activeStyle
                          ? 'bg-[#38B05A] text-black'
                          : 'bg-[#1D1D1D] text-[#8A8A8A] border border-[#2E2E2E] hover:text-[#F5F5F5]'
                      }`}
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
                      }}
                      title={`${track.title} — ${track.artist}`}
                      className={`group relative rounded-lg overflow-hidden border transition-all aspect-[16/10] bg-[#1D1D1D] ${
                        idx === trackIndex
                          ? 'border-[#38B05A] ring-1 ring-[#38B05A]'
                          : 'border-[#2E2E2E] hover:border-[#8A8A8A]'
                      }`}
                    >
                      <img
                        src={`https://i.ytimg.com/vi/${track.videoId}/mqdefault.jpg`}
                        alt={track.title}
                        className="w-full h-full object-cover"
                      />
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
            Arborescence Android importée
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
