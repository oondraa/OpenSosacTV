/**
 * Ikony přehrávače. Vlastní sada na mřížce 24 × 24: tah 2 px se zaoblenými
 * konci, Play a Pauza plné. Jednotný vzhled, žádné „kreslené“ tvary.
 */
import type { ReactNode } from 'react';

function Svg({ children, className }: { children: ReactNode; className?: string }) {
  return (
    <svg
      className={`picon ${className ?? ''}`}
      viewBox="0 0 24 24"
      fill="none"
      stroke="currentColor"
      strokeWidth={2}
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
    >
      {children}
    </svg>
  );
}

export const IconPlay = () => (
  <Svg>
    <path d="M7.5 5.6v12.8a1.2 1.2 0 0 0 1.84 1.01l10.06-6.4a1.2 1.2 0 0 0 0-2.02L9.34 4.6A1.2 1.2 0 0 0 7.5 5.6z" fill="currentColor" stroke="none" />
  </Svg>
);

export const IconPause = () => (
  <Svg>
    <rect x="6" y="4.5" width="4" height="15" rx="1.3" fill="currentColor" stroke="none" />
    <rect x="14" y="4.5" width="4" height="15" rx="1.3" fill="currentColor" stroke="none" />
  </Svg>
);

function Seek({ dir }: { dir: -1 | 1 }) {
  return (
    <Svg>
      {dir < 0 ? (
        <>
          <path d="M4.6 9.2A8 8 0 1 1 4 12" />
          <path d="M4.2 4.5v4.9h4.9" />
        </>
      ) : (
        <>
          <path d="M19.4 9.2A8 8 0 1 0 20 12" />
          <path d="M19.8 4.5v4.9h-4.9" />
        </>
      )}
      <text x="12" y="15.4" textAnchor="middle" fontSize="8.2" fontWeight="700" fill="currentColor" stroke="none" fontFamily="inherit">
        10
      </text>
    </Svg>
  );
}
export const IconBack10 = () => <Seek dir={-1} />;
export const IconForward10 = () => <Seek dir={1} />;

const Speaker = () => <path d="M4 9.5v5a1 1 0 0 0 1 1h2.6l4.1 3.4a.8.8 0 0 0 1.3-.62V5.72a.8.8 0 0 0-1.3-.62L7.6 8.5H5a1 1 0 0 0-1 1z" />;

export const IconVolume = ({ level }: { level: number }) => (
  <Svg>
    <Speaker />
    {level > 0 && <path d="M16.2 9.4a3.8 3.8 0 0 1 0 5.2" />}
    {level > 0.5 && <path d="M18.8 6.8a7.5 7.5 0 0 1 0 10.4" />}
  </Svg>
);

export const IconMuted = () => (
  <Svg>
    <Speaker />
    <path d="M16.5 9.5l5 5M21.5 9.5l-5 5" />
  </Svg>
);

export const IconSubtitles = ({ on }: { on?: boolean }) => (
  <Svg>
    <rect x="3" y="5" width="18" height="14" rx="3.2" fill={on ? 'currentColor' : 'none'} />
    <path d="M7 12.5h3.5M13 12.5h4M7 15.5h6" stroke={on ? '#000' : 'currentColor'} />
  </Svg>
);

export const IconSettings = () => (
  <Svg>
    <path d="M4 7h9M19 7h1M4 17h3M13 17h7" />
    <circle cx="16" cy="7" r="2.6" />
    <circle cx="10" cy="17" r="2.6" />
  </Svg>
);

export const IconNext = () => (
  <Svg>
    <path d="M5.5 6.3v11.4a1 1 0 0 0 1.55.83l8.4-5.7a1 1 0 0 0 0-1.66l-8.4-5.7a1 1 0 0 0-1.55.83z" fill="currentColor" stroke="none" />
    <path d="M19 5.5v13" />
  </Svg>
);

export const IconFullscreen = ({ exit }: { exit?: boolean }) => (
  <Svg>
    {exit ? (
      <path d="M9 4v3.5A1.5 1.5 0 0 1 7.5 9H4M20 9h-3.5A1.5 1.5 0 0 1 15 7.5V4M15 20v-3.5a1.5 1.5 0 0 1 1.5-1.5H20M4 15h3.5A1.5 1.5 0 0 1 9 16.5V20" />
    ) : (
      <path d="M4 9V5.5A1.5 1.5 0 0 1 5.5 4H9M15 4h3.5A1.5 1.5 0 0 1 20 5.5V9M20 15v3.5a1.5 1.5 0 0 1-1.5 1.5H15M9 20H5.5A1.5 1.5 0 0 1 4 18.5V15" />
    )}
  </Svg>
);

export const IconPip = () => (
  <Svg>
    <path d="M20 11V7a2 2 0 0 0-2-2H5a2 2 0 0 0-2 2v10a2 2 0 0 0 2 2h4" />
    <rect x="12.5" y="13" width="8.5" height="6.5" rx="1.4" fill="currentColor" stroke="none" />
  </Svg>
);

export const IconChevronLeft = () => (
  <Svg>
    <path d="M14.5 5.5L8 12l6.5 6.5" />
  </Svg>
);

export const IconCheck = () => (
  <Svg>
    <path d="M5 12.5l4.5 4.5L19 7.5" />
  </Svg>
);

export const IconRetry = () => (
  <Svg>
    <path d="M19.4 9.2A8 8 0 1 0 20 12" />
    <path d="M19.8 4.5v4.9h-4.9" />
  </Svg>
);
