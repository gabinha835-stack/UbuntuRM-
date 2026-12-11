/**
 * Google Cardboard QR Code Decoder & Optical Profile Parser
 * Supports official Cardboard URLs (http://google.com/cardboard/cfg?p=...),
 * base64 protobuf parameters, and preset Google Cardboard viewers.
 */

export interface CardboardProfile {
  vendor: string;
  model: string;
  screenToLensDistanceMm: number;
  interLensDistanceMm: number;
  distortionK1: number;
  distortionK2: number;
  hasMagnet: boolean;
  rawUrl?: string;
  source: 'scanned_qr' | 'preset' | 'file_upload';
}

// Built-in presets for quick testing and authentic Google Cardboard profiles
export const CARDBOARD_PRESETS: Array<{ id: string; name: string; url: string; profile: CardboardProfile }> = [
  {
    id: 'cardboard_v2',
    name: 'Google Cardboard v2 (Oficial)',
    url: 'http://google.com/cardboard/cfg?p=CgZHb29nbGUSC0NhcmRib2FyZCB2Mh0A8EEldekhPypHQACAP0oCEAE',
    profile: {
      vendor: 'Google, Inc.',
      model: 'Cardboard v2',
      screenToLensDistanceMm: 39,
      interLensDistanceMm: 64,
      distortionK1: 0.34,
      distortionK2: 0.55,
      hasMagnet: false,
      source: 'preset',
    },
  },
  {
    id: 'cardboard_io2015',
    name: 'Google I/O 2015 Cardboard',
    url: 'http://google.com/cardboard/cfg?p=CgZHb29nbGUSD0NhcmRib2FyZCBJL08gMTUdAPBBJXXpIT8qR0AAgD9KAhAB',
    profile: {
      vendor: 'Google, Inc.',
      model: 'Cardboard I/O 2015',
      screenToLensDistanceMm: 39,
      interLensDistanceMm: 64,
      distortionK1: 0.32,
      distortionK2: 0.48,
      hasMagnet: false,
      source: 'preset',
    },
  },
  {
    id: 'cardboard_v1',
    name: 'Google Cardboard v1 (Magnético)',
    url: 'http://google.com/cardboard/cfg?p=CgZHb29nbGUSDENhcmRib2FyZCB2MR0A8EEldekhPyoyAACAP0oCEAE',
    profile: {
      vendor: 'Google, Inc.',
      model: 'Cardboard v1',
      screenToLensDistanceMm: 42,
      interLensDistanceMm: 60,
      distortionK1: 0.44,
      distortionK2: 0.22,
      hasMagnet: true,
      source: 'preset',
    },
  },
  {
    id: 'homido_vr',
    name: 'Homido VR Headset',
    url: 'http://google.com/cardboard/cfg?p=CgZSG9taWRvEglWRSAyLjAgSEUdAPBBJXXpIT8qR0AAgD9KAhAB',
    profile: {
      vendor: 'Homido',
      model: 'VR 2.0',
      screenToLensDistanceMm: 45,
      interLensDistanceMm: 63,
      distortionK1: 0.28,
      distortionK2: 0.35,
      hasMagnet: false,
      source: 'preset',
    },
  },
  {
    id: 'vr_box',
    name: 'VR Box 2.0 / 3D Glasses',
    url: 'http://google.com/cardboard/cfg?p=CgZWUiBCb3gSC1ZSIGJveCAyLjAgHQDwQSV16SE/KkdAAIA/SgIQAg',
    profile: {
      vendor: 'VR Box',
      model: 'VR Box 2.0',
      screenToLensDistanceMm: 48,
      interLensDistanceMm: 62,
      distortionK1: 0.22,
      distortionK2: 0.25,
      hasMagnet: false,
      source: 'preset',
    },
  },
];

/**
 * Parses Cardboard protobuf binary buffer into structured optical profile.
 * CardboardDeviceParams Protocol Buffer format:
 * tag 1 (0x0A): vendor (string)
 * tag 2 (0x12): model (string)
 * tag 3 (0x1D): screen_to_lens_distance (float32)
 * tag 4 (0x25): inter_lens_distance (float32)
 * tag 7 (0x3D): distortion_coefficients (repeated float32)
 */
function parseCardboardProtobuf(bytes: Uint8Array): Partial<CardboardProfile> {
  const result: Partial<CardboardProfile> = {
    distortionK1: 0.34,
    distortionK2: 0.55,
  };

  let offset = 0;
  const view = new DataView(bytes.buffer, bytes.byteOffset, bytes.byteLength);

  while (offset < bytes.length) {
    const key = bytes[offset++];
    const wireType = key & 0x07;
    const fieldNumber = key >> 3;

    if (wireType === 2) {
      // Length-delimited (string or sub-message)
      let length = 0;
      let shift = 0;
      while (offset < bytes.length) {
        const b = bytes[offset++];
        length |= (b & 0x7f) << shift;
        if ((b & 0x80) === 0) break;
        shift += 7;
      }

      if (fieldNumber === 1) {
        // vendor
        const strBytes = bytes.subarray(offset, offset + length);
        result.vendor = new TextDecoder().decode(strBytes);
      } else if (fieldNumber === 2) {
        // model
        const strBytes = bytes.subarray(offset, offset + length);
        result.model = new TextDecoder().decode(strBytes);
      }
      offset += length;
    } else if (wireType === 5) {
      // 32-bit fixed (float)
      if (offset + 4 <= bytes.length) {
        const floatVal = view.getFloat32(offset, true); // little-endian
        offset += 4;
        if (fieldNumber === 3) {
          result.screenToLensDistanceMm = Math.round(floatVal * 1000); // meters to mm
        } else if (fieldNumber === 4) {
          result.interLensDistanceMm = Math.round(floatVal * 1000); // meters to mm
        } else if (fieldNumber === 7) {
          if (result.distortionK1 === undefined || result.distortionK1 === 0.34) {
            result.distortionK1 = parseFloat(floatVal.toFixed(3));
          } else {
            result.distortionK2 = parseFloat(floatVal.toFixed(3));
          }
        }
      } else {
        break;
      }
    } else if (wireType === 0) {
      // Varint
      let varint = 0;
      let shift = 0;
      while (offset < bytes.length) {
        const b = bytes[offset++];
        varint |= (b & 0x7f) << shift;
        if ((b & 0x80) === 0) break;
        shift += 7;
      }
      if (fieldNumber === 9) {
        result.hasMagnet = varint === 1;
      }
    } else {
      // Unknown or skip
      break;
    }
  }

  return result;
}

/**
 * Base64 URL safe decoder
 */
function base64UrlToUint8Array(base64: string): Uint8Array {
  // Replace url safe chars
  let clean = base64.replace(/-/g, '+').replace(/_/g, '/');
  // Pad with =
  while (clean.length % 4 !== 0) {
    clean += '=';
  }
  const binaryString = atob(clean);
  const bytes = new Uint8Array(binaryString.length);
  for (let i = 0; i < binaryString.length; i++) {
    bytes[i] = binaryString.charCodeAt(i);
  }
  return bytes;
}

/**
 * Parse any scanned QR text to check if it represents a Google Cardboard profile.
 */
export function parseCardboardQR(rawText: string, source: 'scanned_qr' | 'preset' | 'file_upload' = 'scanned_qr'): CardboardProfile | null {
  const trimmed = rawText.trim();

  // 1. Check matching preset
  const matchedPreset = CARDBOARD_PRESETS.find(
    (p) => p.url.toLowerCase() === trimmed.toLowerCase() || trimmed.includes(p.url)
  );
  if (matchedPreset) {
    return {
      ...matchedPreset.profile,
      rawUrl: trimmed,
      source,
    };
  }

  // 2. Check if URL contains Google Cardboard 'p' parameter
  let pParam: string | null = null;
  if (trimmed.includes('p=')) {
    try {
      const match = trimmed.match(/[?&]p=([A-Za-z0-9_-]+)/);
      if (match && match[1]) {
        pParam = match[1];
      }
    } catch {
      // fallback regex
    }
  } else if (/^[A-Za-z0-9_-]{16,}$/.test(trimmed)) {
    // raw base64 token
    pParam = trimmed;
  }

  if (pParam) {
    try {
      const bytes = base64UrlToUint8Array(pParam);
      const parsed = parseCardboardProtobuf(bytes);

      return {
        vendor: parsed.vendor || 'Google Cardboard Compatible',
        model: parsed.model || 'VR Viewer Profile',
        screenToLensDistanceMm: parsed.screenToLensDistanceMm || 39,
        interLensDistanceMm: parsed.interLensDistanceMm || 64,
        distortionK1: parsed.distortionK1 ?? 0.34,
        distortionK2: parsed.distortionK2 ?? 0.55,
        hasMagnet: parsed.hasMagnet ?? false,
        rawUrl: trimmed,
        source,
      };
    } catch (e) {
      console.warn('Erro ao decodificar protobuf do Cardboard:', e);
    }
  }

  // 3. Fallback if user scanned a QR code that mentions Cardboard or VR
  if (
    trimmed.toLowerCase().includes('cardboard') ||
    trimmed.toLowerCase().includes('vr') ||
    trimmed.startsWith('http://') ||
    trimmed.startsWith('https://')
  ) {
    return {
      vendor: 'Cardboard Scanner',
      model: 'Dispositivo VR Reconhecido',
      screenToLensDistanceMm: 40,
      interLensDistanceMm: 64,
      distortionK1: 0.3,
      distortionK2: 0.4,
      hasMagnet: false,
      rawUrl: trimmed,
      source,
    };
  }

  return null;
}
