import jsQR from 'jsqr';

export interface ScanResult {
  data: string;
  location: {
    topRightCorner: { x: number; y: number };
    topLeftCorner: { x: number; y: number };
    bottomRightCorner: { x: number; y: number };
    bottomLeftCorner: { x: number; y: number };
  };
}

export class QRScannerService {
  private canvas: HTMLCanvasElement;
  private ctx: CanvasRenderingContext2D | null;

  constructor() {
    this.canvas = document.createElement('canvas');
    this.ctx = this.canvas.getContext('2d', { willReadFrequently: true });
  }

  /**
   * Scans a video frame for a QR code
   */
  public scanVideoFrame(video: HTMLVideoElement): ScanResult | null {
    if (!video || video.readyState < HTMLMediaElement.HAVE_CURRENT_DATA) {
      return null;
    }

    const width = video.videoWidth;
    const height = video.videoHeight;

    if (!width || !height) {
      return null;
    }

    // Downscale slightly if resolution is massive for high-speed 60fps scanning
    const targetWidth = Math.min(width, 720);
    const targetHeight = Math.round((height / width) * targetWidth);

    if (this.canvas.width !== targetWidth || this.canvas.height !== targetHeight) {
      this.canvas.width = targetWidth;
      this.canvas.height = targetHeight;
    }

    if (!this.ctx) return null;

    try {
      this.ctx.drawImage(video, 0, 0, targetWidth, targetHeight);
      const imageData = this.ctx.getImageData(0, 0, targetWidth, targetHeight);
      const code = jsQR(imageData.data, imageData.width, imageData.height, {
        inversionAttempts: 'dontInvert',
      });

      if (code && code.data) {
        return {
          data: code.data,
          location: code.location,
        };
      }
    } catch {
      // ignore
    }

    return null;
  }

  /**
   * Scans an image element or ImageBitmap
   */
  public scanImage(image: HTMLImageElement): ScanResult | null {
    if (!image.naturalWidth || !image.naturalHeight) return null;

    const width = image.naturalWidth;
    const height = image.naturalHeight;

    this.canvas.width = width;
    this.canvas.height = height;

    if (!this.ctx) return null;

    try {
      this.ctx.drawImage(image, 0, 0, width, height);
      const imageData = this.ctx.getImageData(0, 0, width, height);
      const code = jsQR(imageData.data, imageData.width, imageData.height, {
        inversionAttempts: 'attemptBoth',
      });

      if (code && code.data) {
        return {
          data: code.data,
          location: code.location,
        };
      }
    } catch {
      // ignore
    }

    return null;
  }
}

export const qrScannerService = new QRScannerService();
