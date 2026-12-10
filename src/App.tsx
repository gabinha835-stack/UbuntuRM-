/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

/**
 * @license
 * SPDX-License-Identifier: Apache-2.0
 */

import React, { useState, useEffect } from 'react';
import { LayoutDashboard, Building2, Calculator, ListPlus, RotateCcw } from 'lucide-react';
import { AppConfig, Store, FinancingPlan } from './types';
import { defaultAppConfig, initialStores, initialPlans, initialInstallmentPaidStates } from './utils/mockData';
import { colorThemes, currencySymbolsList } from './utils/theme';
import Header from './components/Header';
import Analytics from './components/Analytics';
import StoreList from './components/StoreList';
import FinancingCalculator from './components/FinancingCalculator';
import AmortizationDetails from './components/AmortizationDetails';

export default function App() {
  // Load initial configurations from localStorage or fallback to defaults
  const [config, setConfig] = useState<AppConfig>(() => {
    const saved = localStorage.getItem('fin_config');
    return saved ? JSON.parse(saved) : defaultAppConfig;
  });

  const [stores, setStores] = useState<Store[]>(() => {
    const saved = localStorage.getItem('fin_stores');
    return saved ? JSON.parse(saved) : initialStores;
  });

  const [plans, setPlans] = useState<FinancingPlan[]>(() => {
    const saved = localStorage.getItem('fin_plans');
    return saved ? JSON.parse(saved) : initialPlans;
  });

  const [paidStates, setPaidStates] = useState<Record<string, boolean[]>>(() => {
    const saved = localStorage.getItem('fin_paid_states');
    return saved ? JSON.parse(saved) : initialInstallmentPaidStates;
  });

  const [selectedTab, setSelectedTab] = useState<'dashboard' | 'stores' | 'calculator' | 'agreements'>('dashboard');
  const [selectedStoreFilter, setSelectedStoreFilter] = useState<string | null>(null);

  // Sync state to localStorage triggers
  useEffect(() => {
    localStorage.setItem('fin_config', JSON.stringify(config));
  }, [config]);

  useEffect(() => {
    localStorage.setItem('fin_stores', JSON.stringify(stores));
  }, [stores]);

  useEffect(() => {
    localStorage.setItem('fin_plans', JSON.stringify(plans));
  }, [plans]);

  useEffect(() => {
    localStorage.setItem('fin_paid_states', JSON.stringify(paidStates));
  }, [paidStates]);

  const activeTheme = colorThemes[config.themeColor] || colorThemes.emerald;

  // Handlers for Stores
  const handleAddStore = (newStore: Store) => {
    setStores((prev) => [newStore, ...prev]);
  };

  const handleEditStore = (updatedStore: Store) => {
    setStores((prev) => prev.map((s) => (s.id === updatedStore.id ? updatedStore : s)));
  };

  const handleDeleteStore = (storeId: string) => {
    setStores((prev) => prev.filter((s) => s.id !== storeId));
  };

  // Handlers for Financing Plans
  const handleAddPlan = (newPlan: FinancingPlan) => {
    setPlans((prev) => [newPlan, ...prev]);
    // Initialize paid state with 'false' values for all installments
    setPaidStates((prev) => ({
      ...prev,
      [newPlan.id]: Array(newPlan.installmentsCount).fill(false),
    }));
  };

  const handleDeletePlan = (planId: string) => {
    setPlans((prev) => prev.filter((p) => p.id !== planId));
    setPaidStates((prev) => {
      const copy = { ...prev };
      delete copy[planId];
      return copy;
    });
  };

  const handleToggleInstallmentPaid = (planId: string, installmentIndex: number) => {
    setPaidStates((prev) => {
      const currentArray = prev[planId] || [];
      const newArray = [...currentArray];
      // Toggle
      newArray[installmentIndex] = !newArray[installmentIndex];
      return {
        ...prev,
        [planId]: newArray,
      };
    });
  };

  const handleConfigChange = (newConfig: AppConfig) => {
    setConfig(newConfig);
  };

  // Quick reset to defaults to clear database
  const handleResetToDefaults = () => {
    if (confirm('Atenção: deseja restaurar os dados originais de simulação? Isso apagará as lojas ou parcelas que você mesmo adicionou.')) {
      setConfig(defaultAppConfig);
      setStores(initialStores);
      setPlans(initialPlans);
      setPaidStates(initialInstallmentPaidStates);
      setSelectedStoreFilter(null);
      setSelectedTab('dashboard');
    }
  };

  return (
    <div className="min-h-screen bg-[#F0F2F5] text-gray-800 font-sans selection:bg-blue-100 flex flex-col md:flex-row relative">
      
      {/* Absolute Left Sidebar for premium desktop layout, collapsing cleanly on small viewports */}
      <aside className="w-full md:w-[280px] bg-white border-b md:border-b-0 md:border-r border-[#E2E8F0] flex flex-col p-6 shrink-0 md:h-screen md:sticky md:top-0 justify-between z-10 shadow-xs">
        <div className="space-y-8">
          
          {/* Brand & Decorative Geometric Tag */}
          <div className="flex items-center gap-3">
            <div className={`w-9 h-9 ${activeTheme.primary} rounded-lg flex items-center justify-center text-white shadow-sm font-bold text-lg select-none font-display`}>
              FL
            </div>
            <div>
              <span className="font-display font-bold text-lg tracking-tight block text-gray-900 leading-none">FinanciaLoja</span>
              <span className="text-[10px] font-bold text-[#3182CE] uppercase tracking-widest font-mono mt-1 block">Sistemas v2.0</span>
            </div>
          </div>

          {/* Navigation Items - Structured Sidebar */}
          <nav className="flex flex-wrap md:flex-col gap-1.5" id="sidebar-navigation">
            <button
              onClick={() => setSelectedTab('dashboard')}
              className={`cursor-pointer w-auto md:w-full inline-flex items-center gap-3 px-4 py-3 text-sm font-semibold rounded-lg transition-all ${
                selectedTab === 'dashboard'
                  ? 'bg-[#EBF8FF] text-[#2B6CB0]'
                  : 'text-gray-500 hover:text-gray-900 hover:bg-gray-50'
              }`}
            >
              <LayoutDashboard className="w-4.5 h-4.5 shrink-0 text-gray-400" />
              Painel Geral
            </button>

            <button
              onClick={() => setSelectedTab('stores')}
              className={`cursor-pointer w-auto md:w-full inline-flex items-center gap-3 px-4 py-3 text-sm font-semibold rounded-lg transition-all ${
                selectedTab === 'stores'
                  ? 'bg-[#EBF8FF] text-[#2B6CB0]'
                  : 'text-gray-500 hover:text-gray-900 hover:bg-gray-50'
              }`}
            >
              <Building2 className="w-4.5 h-4.5 shrink-0 text-gray-400" />
              Controle de Lojas
            </button>

            <button
              onClick={() => setSelectedTab('calculator')}
              className={`cursor-pointer w-auto md:w-full inline-flex items-center gap-3 px-4 py-3 text-sm font-semibold rounded-lg transition-all ${
                selectedTab === 'calculator'
                  ? 'bg-[#EBF8FF] text-[#2B6CB0]'
                  : 'text-gray-500 hover:text-gray-900 hover:bg-gray-50'
              }`}
            >
              <Calculator className="w-4.5 h-4.5 shrink-0 text-gray-400" />
              Simular & Contratar
            </button>

            <button
              onClick={() => setSelectedTab('agreements')}
              className={`cursor-pointer w-auto md:w-full inline-flex items-center gap-3 px-4 py-3 text-sm font-semibold rounded-lg transition-all ${
                selectedTab === 'agreements'
                  ? 'bg-[#EBF8FF] text-[#2B6CB0]'
                  : 'text-gray-500 hover:text-gray-900 hover:bg-gray-50'
              }`}
            >
              <ListPlus className="w-4.5 h-4.5 shrink-0 text-gray-400" />
              Parcelas & Quitações
            </button>
          </nav>
        </div>

        {/* Sidebar Footer Component Info & Symbol Switch Box */}
        <div className="mt-6 md:mt-8 pt-4 border-t border-gray-100 space-y-4">
          <div className="bg-gray-50/80 rounded-xl p-4 border border-[#E2E8F0]">
            <div className="text-[10px] font-bold text-gray-400 uppercase tracking-wider font-mono">Símbolo Ativo</div>
            <div className="flex items-center gap-2.5 mt-1.5">
              <div className="text-2xl font-black text-[#2B6CB0] font-display">{config.currencySymbol}</div>
              <div className="text-xs text-gray-500 font-medium leading-tight">
                {currencySymbolsList.find(s => s.value === config.currencySymbol)?.label || 'Real (R$)'}
              </div>
            </div>
          </div>

          <div className="flex items-center justify-between">
            <button
              onClick={handleResetToDefaults}
              id="reset-defaults-btn"
              className="cursor-pointer inline-flex items-center gap-1.5 text-xs text-gray-400 hover:text-[#2B6CB0] font-medium transition py-1"
              title="Resetar dados locais de demonstração"
            >
              <RotateCcw className="w-3.5 h-3.5" />
              Restaurar Originais
            </button>
            <span className="text-[10px] text-gray-400 font-mono">UTC 2026</span>
          </div>
        </div>
      </aside>

      {/* Main Flow Canvas Row */}
      <div className="flex-1 min-w-0 p-4 sm:p-6 lg:p-8 overflow-y-auto">
        <div className="max-w-7xl mx-auto space-y-8">
          
          {/* Universal Header Settings & KPIs */}
          <Header
            config={config}
            onConfigChange={handleConfigChange}
            stores={stores}
            plans={plans}
            paidStates={paidStates}
            theme={activeTheme}
          />

          {/* Render Active Panels and Tabs */}
          <main className="pb-16" id="tab-holder-pane">
            {selectedTab === 'dashboard' && (
              <div className="animate-in fade-in duration-200">
                <Analytics
                  config={config}
                  plans={plans}
                  stores={stores}
                  theme={activeTheme}
                  paidStates={paidStates}
                />
              </div>
            )}

            {selectedTab === 'stores' && (
              <div className="animate-in fade-in duration-200">
                <StoreList
                  config={config}
                  stores={stores}
                  plans={plans}
                  onAddStore={handleAddStore}
                  onEditStore={handleEditStore}
                  onDeleteStore={handleDeleteStore}
                  theme={activeTheme}
                  onSelectStoreFilter={setSelectedStoreFilter}
                  selectedStoreFilter={selectedStoreFilter}
                />
              </div>
            )}

            {selectedTab === 'calculator' && (
              <div className="animate-in fade-in duration-200">
                <FinancingCalculator
                  config={config}
                  stores={stores}
                  onAddPlan={handleAddPlan}
                  theme={activeTheme}
                />
              </div>
            )}

            {selectedTab === 'agreements' && (
              <div className="animate-in fade-in duration-200">
                <AmortizationDetails
                  config={config}
                  stores={stores}
                  plans={plans}
                  paidStates={paidStates}
                  onToggleInstallmentPaid={handleToggleInstallmentPaid}
                  onDeletePlan={handleDeletePlan}
                  theme={activeTheme}
                  selectedStoreFilter={selectedStoreFilter}
                />
              </div>
            )}
          </main>
        </div>
      </div>
    </div>
  );
}

