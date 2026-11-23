import { useDesignSystem } from '../../shared/design-system/index.ts';
import back from './assets/back.svg';
import backDark from './assets/back-dark.svg';
import search from './assets/search.svg';
import memberSearch from './assets/member-search.svg';
import searchDark from './assets/search-dark.svg';
import download from './assets/download.svg';
import downloadDark from './assets/download-dark.svg';
import memberBell from './assets/member-bell.svg';
import memberBellDark from './assets/member-bell-dark.svg';

const icons = {
  back: [back, backDark],
  search: [search, searchDark],
  memberSearch: [memberSearch, searchDark],
  download: [download, downloadDark],
  memberBell: [memberBell, memberBellDark],
};

export function LeaderIcon({ name }: { name: keyof typeof icons }) {
  const { resolvedMode } = useDesignSystem();
  return <img src={icons[name][resolvedMode === 'dark' ? 1 : 0]} alt="" />;
}
