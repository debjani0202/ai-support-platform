import { useContext } from 'react';
import { ThemeContext, type ThemeContextType } from './themeContextDef';

const defaultFallbackThemeContext: ThemeContextType = {
  theme: 'system',
  resolvedTheme: 'light',
  setTheme: () => {},
  toggleTheme: () => {},
};

export const useTheme = (): ThemeContextType => {
  const context = useContext(ThemeContext);
  if (!context) {
    return defaultFallbackThemeContext;
  }
  return context;
};
