import { useState } from 'react';
import type { InputHTMLAttributes } from 'react';
import { useFocusable } from '@noriginmedia/norigin-spatial-navigation';
import type { UseFocusableResult } from '@noriginmedia/norigin-spatial-navigation';
import { scrollToFocus } from './focus';
import { TV_APP } from '../input';

interface FocusInputProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'onFocus'> {
  focusKey?: string;
  onSubmit?: () => void;
}

/**
 * Textové pole ovladatelné šipkami. Fokus ze spatial navigation dá DOM fokus
 * na <input>, takže TV prohlížeč otevře systémovou klávesnici.
 * Šipky vlevo/vpravo nechává kurzoru v textu, nahoru/dolů opouští pole.
 *
 * V aplikaci pro Android TV je pole jen pro čtení, dokud na něm nestiskneš OK.
 * Jinak by klávesnice vyskočila hned, jak na pole dojede fokus, a zakryla by
 * obrazovku i ovládání šipkami.
 */
export function FocusInput({ focusKey, onSubmit, className = '', ...rest }: FocusInputProps) {
  const [editing, setEditing] = useState(!TV_APP);
  const { ref, focused, focusSelf }: UseFocusableResult<HTMLInputElement> = useFocusable<object, HTMLInputElement>({
    focusKey,
    onEnterPress: () => {
      if (!editing) {
        setEditing(true);
        // Až po vykreslení bez readOnly, jinak se klávesnice neotevře.
        requestAnimationFrame(() => ref.current?.focus());
        return;
      }
      ref.current?.focus();
      onSubmit?.();
    },
    onArrowPress: (dir: string): boolean => {
      const el: HTMLInputElement | null = ref.current;
      if (!el || (dir !== 'left' && dir !== 'right')) return true;
      // Uvnitř textu se kurzor hýbe normálně, ven jen z okraje.
      const atStart = el.selectionStart === 0 && el.selectionEnd === 0;
      const atEnd = el.selectionStart === el.value.length;
      return (dir === 'left' && atStart) || (dir === 'right' && atEnd);
    },
    onFocus: (layout, _p, details) => scrollToFocus(layout.node, 'nearest', details),
  });

  return (
    <input
      ref={ref}
      className={`input ${className} ${focused ? 'is-focused' : ''}`}
      onMouseDown={() => focusSelf()}
      {...rest}
      readOnly={!editing || rest.readOnly}
      onBlur={(e) => {
        if (TV_APP) setEditing(false);
        rest.onBlur?.(e);
      }}
    />
  );
}
