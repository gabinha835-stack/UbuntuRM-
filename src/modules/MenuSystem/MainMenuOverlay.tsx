import React, { useState } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import { Home, Smartphone, Gamepad2, Folder, AppWindow, Settings, Search, X, Sparkles, Terminal } from 'lucide-react';
import { MenuCategory, WindowId } from '../../types';

interface MainMenuOverlayProps {
  isOpen: boolean;
  onClose: () => void;
  onSelectCategory: (category: MenuCategory) => void;
  onOpenWindow: (id: WindowId) => void;
  eye?: 'left' | 'right' | 'mono';
}

export const MainMenuOverlay: React.FC<MainMenuOverlayProps> = ({
  isOpen,
  onClose,
  onSelectCategory,
  onOpenWindow,
  eye = 'mono',
}) => {
  const [searchTerm, setSearchTerm] = useState('');

  const menuItems: Array<{
    id: MenuCategory;
    windowId: WindowId;
    label: string;
    description: string;
    icon: React.ReactNode;
    color: string;
  }> = [
    {
      id: 'HOME',
      windowId: 'home',
      label: 'HOME',
      description: 'Painel geral, status do sensor óptico e atalhos rápidos',
      icon: <Home className="w-6 h-6" />,
      color: 'from-orange-500 to-amber-600',
    },
    {
      id: 'APPS',
      windowId: 'apps',
      label: 'APPS',
      description: 'Aplicativos, calculadora espacial e monitor de sistema',
      icon: <Smartphone className="w-6 h-6" />,
      color: 'from-blue-500 to-cyan-600',
    },
    {
      id: 'GAMES',
      windowId: 'games',
      label: 'GAMES',
      description: 'Jogos holográficos que interagem com o ambiente real',
      icon: <Gamepad2 className="w-6 h-6" />,
      color: 'from-purple-500 to-pink-600',
    },
    {
      id: 'FILES',
      windowId: 'files',
      label: 'FILES',
      description: 'Explorador de arquivos Nautilus para Realidade Mista',
      icon: <Folder className="w-6 h-6" />,
      color: 'from-emerald-500 to-teal-600',
    },
    {
      id: 'WINDOWS',
      windowId: 'windows',
      label: 'WINDOWS',
      description: 'Gerenciador de janelas espaciais e organização de tela',
      icon: <AppWindow className="w-6 h-6" />,
      color: 'from-indigo-500 to-blue-600',
    },
    {
      id: 'SETTINGS',
      windowId: 'settings',
      label: 'SETTINGS',
      description: 'Configurações de câmera, opacidade e calibração de gestos',
      icon: <Settings className="w-6 h-6" />,
      color: 'from-zinc-500 to-neutral-700',
    },
  ];

  const filteredItems = menuItems.filter(
    (item) =>
      item.label.toLowerCase().includes(searchTerm.toLowerCase()) ||
      item.description.toLowerCase().includes(searchTerm.toLowerCase())
  );

  const handleItemClick = (item: typeof menuItems[0]) => {
    onSelectCategory(item.id);
    onOpenWindow(item.windowId);
    onClose();
  };

  const posMode = eye === 'mono' ? 'fixed' : 'absolute';
  const cardMaxWidth = eye === 'mono' ? 'max-w-2xl' : 'max-w-md';

  return (
    <AnimatePresence>
      {isOpen && (
        <div className={`${posMode} inset-0 z-50 flex items-center justify-center p-3 select-none`}>
          {/* Backdrop Blur Preserving Camera Visibility */}
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.2 }}
            onClick={onClose}
            className="absolute inset-0 bg-[#0f0c14]/65 backdrop-blur-xl"
          />

          {/* Menu Modal Card */}
          <motion.div
            initial={{ opacity: 0, scale: 0.94, y: 15 }}
            animate={{ opacity: 1, scale: 1, y: 0 }}
            exit={{ opacity: 0, scale: 0.94, y: 15 }}
            transition={{ type: 'spring', damping: 25, stiffness: 300 }}
            className={`relative w-full ${cardMaxWidth} max-h-[85vh] rounded-3xl bg-[#1e1a22]/85 border border-white/20 shadow-2xl p-4 sm:p-6 flex flex-col text-white overflow-hidden`}
          >
            {/* Ambient subtle glow */}
            <div className="absolute top-0 right-1/4 w-64 h-64 bg-[#E95420]/15 rounded-full blur-3xl pointer-events-none" />

            {/* Menu Header */}
            <div className="relative z-10 flex items-start justify-between pb-4 border-b border-white/10 shrink-0">
              <div>
                <div className="flex items-center gap-2 mb-1">
                  <span className="w-3 h-3 rounded-full bg-[#E95420] animate-pulse" />
                  <h1 className="text-2xl font-black tracking-widest text-white">
                    UBUNTURM
                  </h1>
                </div>
                <p className="text-xs text-neutral-300">
                  "Realidade mista com a liberdade do Linux."
                </p>
              </div>

              <button
                onClick={onClose}
                className="p-2 rounded-xl bg-white/5 hover:bg-white/15 text-neutral-300 hover:text-white transition-colors cursor-pointer"
                title="Fechar Menu"
              >
                <X className="w-5 h-5" />
              </button>
            </div>

            {/* Search Input for Fast Filtering */}
            <div className="relative z-10 my-4 shrink-0">
              <div className="relative flex items-center">
                <Search className="absolute left-3.5 w-4 h-4 text-neutral-400 pointer-events-none" />
                <input
                  type="text"
                  value={searchTerm}
                  onChange={(e) => setSearchTerm(e.target.value)}
                  placeholder="Pesquisar opções do UbuntuRM..."
                  className="w-full pl-10 pr-4 py-2.5 rounded-xl bg-black/40 border border-white/15 text-white placeholder-neutral-400 text-xs focus:outline-none focus:border-[#E95420]/70 transition-all"
                  autoFocus
                />
                {searchTerm && (
                  <button
                    onClick={() => setSearchTerm('')}
                    className="absolute right-3 p-1 text-neutral-400 hover:text-white text-xs"
                  >
                    Limpar
                  </button>
                )}
              </div>
            </div>

            {/* Menu Options Grid (HOME, APPS, GAMES, FILES, WINDOWS, SETTINGS) */}
            <div className="relative z-10 flex-1 overflow-y-auto pr-1">
              <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-3">
                {filteredItems.map((item) => (
                  <button
                    key={item.id}
                    id={`menu-item-${item.id.toLowerCase()}`}
                    onClick={() => handleItemClick(item)}
                    className="p-4 rounded-2xl bg-white/5 hover:bg-white/10 border border-white/10 flex flex-col text-left gap-2 transition-all duration-200 hover:scale-[1.02] hover:border-white/20 active:scale-[0.98] group cursor-pointer"
                  >
                    <div
                      className={`w-12 h-12 rounded-xl bg-gradient-to-tr ${item.color} flex items-center justify-center text-white shadow-md group-hover:shadow-lg transition-shadow`}
                    >
                      {item.icon}
                    </div>

                    <div className="mt-1">
                      <div className="flex items-center justify-between">
                        <span className="text-sm font-bold tracking-wider text-white">
                          {item.label}
                        </span>
                        <span className="text-[10px] text-[#E95420] font-mono opacity-0 group-hover:opacity-100 transition-opacity">
                          ABRIR →
                        </span>
                      </div>
                      <p className="text-[11px] text-neutral-400 line-clamp-2 leading-relaxed mt-0.5">
                        {item.description}
                      </p>
                    </div>
                  </button>
                ))}
              </div>
            </div>

            {/* Footer with quick prompt */}
            <div className="relative z-10 mt-4 pt-3 border-t border-white/10 flex items-center justify-between text-[11px] text-neutral-400 shrink-0">
              <span className="flex items-center gap-1.5">
                <Sparkles className="w-3.5 h-3.5 text-[#E95420]" />
                Camada digital projetada sobre o ambiente físico
              </span>
              <button
                onClick={() => {
                  onOpenWindow('terminal');
                  onClose();
                }}
                className="flex items-center gap-1 text-xs text-[#E95420] hover:underline cursor-pointer"
              >
                <Terminal className="w-3.5 h-3.5" />
                <span>Abrir Terminal</span>
              </button>
            </div>
          </motion.div>
        </div>
      )}
    </AnimatePresence>
  );
};
