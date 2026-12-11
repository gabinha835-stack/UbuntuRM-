import React, { useState } from 'react';
import { Folder, FileText, Image as ImageIcon, Code, ArrowLeft, Download, HardDrive } from 'lucide-react';

interface VirtualFile {
  name: string;
  type: 'folder' | 'text' | 'image' | 'code';
  size: string;
  content?: string;
}

export const FilesContent: React.FC = () => {
  const [currentPath, setCurrentPath] = useState('/home/ubunturm');
  const [selectedFile, setSelectedFile] = useState<VirtualFile | null>(null);

  const fileTree: Record<string, VirtualFile[]> = {
    '/home/ubunturm': [
      { name: 'Documentos', type: 'folder', size: '3 itens' },
      { name: 'Imagens_MR', type: 'folder', size: '2 itens' },
      { name: 'HandTracking_Models', type: 'folder', size: '4 itens' },
      {
        name: 'README_UbuntuRM.txt',
        type: 'text',
        size: '1.2 KB',
        content: `UbuntuRM - Realidade Mista
=============================
Bem-vindo ao UbuntuRM.
Uma interface de realidade mista desenhada para Android utilizando a câmera real do dispositivo como plano de fundo imersivo.

Recursos Ativos:
- Passthrough direto da câmera traseira e frontal
- HandTrackingSystem modular pronto para landmarks e gestos
- Gerenciador de janelas com física suave e suporte a toque e cursor espacial.`,
      },
      {
        name: 'camera_pipeline.sh',
        type: 'code',
        size: '840 B',
        content: `#!/bin/bash
# Inicialização do pipeline de vídeo MR de baixa latência
echo "[UbuntuRM] Ativando stream da câmera do Android..."
modprobe android_camera_vpu
set_latency_target 12ms
enable_gesture_bus --engine=HandTrackingSystem`,
      },
    ],
    '/home/ubunturm/Documentos': [
      {
        name: 'Guia_de_Gestos.txt',
        type: 'text',
        size: '560 B',
        content: `Mapeamento de Gestos Futuros do HandTrackingSystem:
1. Pinça (Pinch Thumb+Index): Clique e seleção de botões/janelas
2. Mão Fechada (Fist Grab): Segurar e arrastar janelas pelo espaço
3. Palma Aberta: Abrir ou fechar o menu principal UBUNTURM
4. Apontar (Point): Mirar em elementos da interface`,
      },
      {
        name: 'especificacao_arquitetura.txt',
        type: 'text',
        size: '920 B',
        content: `Arquitetura Modular UbuntuRM:
- CameraSystem: Câmera física em tela cheia com auto-aspect
- WindowSystem: Janelas translúcidas posicionáveis livremente
- HandTrackingSystem: Processamento modular de landmarks da mão
- GestureSystem: Tradutor de gestos espaciais`,
      },
    ],
    '/home/ubunturm/Imagens_MR': [
      { name: 'captura_camera_real_01.png', type: 'image', size: '2.4 MB', content: 'Captura estéreo em alta fidelidade da câmera traseira.' },
      { name: 'calibracao_sensor.png', type: 'image', size: '1.1 MB', content: 'Retícula de alinhamento com o ambiente físico.' },
    ],
    '/home/ubunturm/HandTracking_Models': [
      { name: 'hand_landmarks_21.tflite', type: 'code', size: '12.8 MB', content: 'Pesos de rede neural de 21 pontos da mão real.' },
      { name: 'palm_detection.bin', type: 'code', size: '4.2 MB', content: 'Classificador de âncora de palma da mão.' },
      { name: 'gesture_classifier.json', type: 'code', size: '18 KB', content: 'Limiares de curvatura dos dedos para detecção de pinça.' },
    ],
  };

  const currentFiles = fileTree[currentPath] || [];

  const handleOpenItem = (item: VirtualFile) => {
    if (item.type === 'folder') {
      const next = `${currentPath}/${item.name}`;
      setCurrentPath(next);
      setSelectedFile(null);
    } else {
      setSelectedFile(item);
    }
  };

  const handleGoBack = () => {
    if (currentPath === '/home/ubunturm') return;
    const parts = currentPath.split('/');
    parts.pop();
    setCurrentPath(parts.join('/') || '/home/ubunturm');
    setSelectedFile(null);
  };

  return (
    <div className="p-4 h-full flex flex-col text-white overflow-hidden">
      {/* Path Bar */}
      <div className="flex items-center gap-2 pb-3 border-b border-white/10 shrink-0">
        <button
          onClick={handleGoBack}
          disabled={currentPath === '/home/ubunturm'}
          className="p-1.5 rounded-lg bg-white/5 hover:bg-white/10 disabled:opacity-30 disabled:cursor-not-allowed text-neutral-300 cursor-pointer"
        >
          <ArrowLeft className="w-4 h-4" />
        </button>

        <div className="flex-1 px-3 py-1.5 rounded-lg bg-black/40 border border-white/10 text-xs font-mono text-neutral-300 truncate">
          {currentPath}
        </div>

        <div className="flex items-center gap-1.5 text-[11px] text-neutral-400">
          <HardDrive className="w-3.5 h-3.5 text-emerald-400" />
          <span>48 GB livres</span>
        </div>
      </div>

      {/* Main File Explorer Split */}
      <div className="flex-1 flex gap-3 pt-3 overflow-hidden">
        {/* File List */}
        <div className="flex-1 overflow-y-auto space-y-1 pr-1">
          {currentFiles.map((file) => (
            <div
              key={file.name}
              onClick={() => handleOpenItem(file)}
              className={`p-2.5 rounded-xl border flex items-center justify-between cursor-pointer transition-all ${
                selectedFile?.name === file.name
                  ? 'bg-[#E95420]/20 border-[#E95420]/50'
                  : 'bg-white/5 hover:bg-white/10 border-white/5'
              }`}
            >
              <div className="flex items-center gap-2.5 min-w-0">
                {file.type === 'folder' && <Folder className="w-4 h-4 text-amber-400 shrink-0" />}
                {file.type === 'text' && <FileText className="w-4 h-4 text-blue-400 shrink-0" />}
                {file.type === 'image' && <ImageIcon className="w-4 h-4 text-purple-400 shrink-0" />}
                {file.type === 'code' && <Code className="w-4 h-4 text-emerald-400 shrink-0" />}
                <span className="text-xs text-neutral-200 truncate">{file.name}</span>
              </div>
              <span className="text-[10px] text-neutral-400 font-mono shrink-0">{file.size}</span>
            </div>
          ))}
        </div>

        {/* File Preview Panel */}
        {selectedFile && (
          <div className="w-1/2 p-3 rounded-xl bg-black/50 border border-white/10 flex flex-col text-xs overflow-hidden">
            <div className="flex items-center justify-between pb-2 border-b border-white/10 shrink-0">
              <span className="font-semibold text-neutral-200 truncate">{selectedFile.name}</span>
              <span className="text-[10px] text-neutral-400 font-mono">{selectedFile.size}</span>
            </div>
            <div className="flex-1 overflow-y-auto pt-2 font-mono text-[11px] text-neutral-300 whitespace-pre-wrap leading-relaxed">
              {selectedFile.content || 'Sem pré-visualização.'}
            </div>
          </div>
        )}
      </div>
    </div>
  );
};
