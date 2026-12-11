import React, { useEffect, useRef } from 'react';

interface CameraRendererGLProps {
  videoElement: HTMLVideoElement | null;
  splitScreen: boolean;
  splitMode: 'halves' | 'stereoscopic';
  fisheyeEnabled: boolean;
  fisheyeIntensity: number;
}

const VS_SOURCE = `
  attribute vec2 a_position;
  attribute vec2 a_texCoord;
  varying vec2 v_texCoord;
  void main() {
    gl_Position = vec4(a_position, 0.0, 1.0);
    v_texCoord = a_texCoord;
  }
`;

const FS_SOURCE = `
  precision mediump float;
  uniform sampler2D u_image;
  uniform float u_splitScreen;      // 0.0 = single, 1.0 = split
  uniform float u_splitMode;        // 0.0 = halves (camera divided in half), 1.0 = stereoscopic
  uniform float u_fisheye;          // 0.0 = flat/disabled, 1.0 = fisheye active
  uniform float u_intensity;        // distortion strength (0.1 - 1.0)
  uniform vec2 u_resolution;
  varying vec2 v_texCoord;

  void main() {
    vec2 uv = v_texCoord;

    if (u_splitScreen > 0.5) {
      // SPLIT SCREEN VR MODE (Google Cardboard SBS)
      bool isLeft = uv.x < 0.5;

      // Draw Center Divider Line for Cardboard headset alignment
      float distFromCenter = abs(uv.x - 0.5);
      if (distFromCenter < 0.0025) {
        // Vertical black separator line
        gl_FragColor = vec4(0.02, 0.02, 0.02, 1.0);
        return;
      }

      // Cardboard alignment notch (small white marks at center top and bottom)
      if (distFromCenter < 0.005 && (uv.y < 0.03 || uv.y > 0.97)) {
        gl_FragColor = vec4(0.9, 0.9, 0.9, 1.0);
        return;
      }

      // Normalized coordinates inside the eye viewport [0.0 to 1.0]
      vec2 eyeUv;
      if (isLeft) {
        eyeUv = vec2(uv.x * 2.0, uv.y);
      } else {
        eyeUv = vec2((uv.x - 0.5) * 2.0, uv.y);
      }

      // Source video sampling coordinates
      vec2 sampleUv;
      if (u_splitMode < 0.5) {
        // HALVES MODE: "uma parte da câmera fica de um lado e do outro"
        // Left viewport gets left half of camera [0.0 to 0.5], Right viewport gets right half [0.5 to 1.0]
        if (isLeft) {
          sampleUv = vec2(eyeUv.x * 0.5, eyeUv.y);
        } else {
          sampleUv = vec2(0.5 + eyeUv.x * 0.5, eyeUv.y);
        }
      } else {
        // STEREOSCOPIC MODE: Both viewports show full camera view with parallax shift
        float ipdShift = isLeft ? 0.015 : -0.015;
        sampleUv = vec2(clamp(eyeUv.x + ipdShift, 0.0, 1.0), eyeUv.y);
      }

      // APPLY FISHEYE LENS DISTORTION (if enabled)
      if (u_fisheye > 0.5 && u_intensity > 0.01) {
        vec2 eyeCenter = vec2(0.5, 0.5);
        vec2 d = eyeUv - eyeCenter;
        // Aspect ratio correction for circular optical barrel
        float aspect = (u_resolution.x * 0.5) / u_resolution.y;
        vec2 dCorrected = vec2(d.x * aspect, d.y);
        float r2 = dot(dCorrected, dCorrected);

        // Barrel distortion polynomial factor
        float factor = 1.0 + r2 * (u_intensity * 1.8);
        vec2 distortedEyeUv = eyeCenter + d * factor;

        // Circular optical vignette boundary (simulates Cardboard VR lens chamber)
        float lensRadiusSq = dot(dCorrected, dCorrected);
        if (lensRadiusSq > 0.65 || distortedEyeUv.x < 0.0 || distortedEyeUv.x > 1.0 || distortedEyeUv.y < 0.0 || distortedEyeUv.y > 1.0) {
          gl_FragColor = vec4(0.01, 0.01, 0.02, 1.0);
          return;
        }

        // Recompute sample coordinates with distorted UV
        if (u_splitMode < 0.5) {
          if (isLeft) {
            sampleUv = vec2(distortedEyeUv.x * 0.5, distortedEyeUv.y);
          } else {
            sampleUv = vec2(0.5 + distortedEyeUv.x * 0.5, distortedEyeUv.y);
          }
        } else {
          float ipdShift = isLeft ? 0.015 : -0.015;
          sampleUv = vec2(clamp(distortedEyeUv.x + ipdShift, 0.0, 1.0), distortedEyeUv.y);
        }

        // Lens chromatic aberration edge highlight for realistic VR glass
        vec4 col = texture2D(u_image, sampleUv);
        // Vignette dropoff at edges
        float vignette = 1.0 - smoothstep(0.4, 0.65, lensRadiusSq);
        gl_FragColor = vec4(col.rgb * vignette, 1.0);
      } else {
        // Flat, undistorted view (Fisheye removed by Cardboard QR code!)
        gl_FragColor = texture2D(u_image, sampleUv);
      }
    } else {
      // SINGLE SCREEN MODE
      if (u_fisheye > 0.5 && u_intensity > 0.01) {
        vec2 center = vec2(0.5, 0.5);
        vec2 d = uv - center;
        float aspect = u_resolution.x / u_resolution.y;
        vec2 dCorrected = vec2(d.x * aspect, d.y);
        float r2 = dot(dCorrected, dCorrected);

        float factor = 1.0 + r2 * (u_intensity * 1.2);
        vec2 distorted = center + d * factor;

        float lensRadiusSq = dot(dCorrected, dCorrected);
        if (lensRadiusSq > 0.75 || distorted.x < 0.0 || distorted.x > 1.0 || distorted.y < 0.0 || distorted.y > 1.0) {
          gl_FragColor = vec4(0.02, 0.02, 0.03, 1.0);
          return;
        }

        vec4 col = texture2D(u_image, distorted);
        float vignette = 1.0 - smoothstep(0.45, 0.75, lensRadiusSq);
        gl_FragColor = vec4(col.rgb * vignette, 1.0);
      } else {
        gl_FragColor = texture2D(u_image, uv);
      }
    }
  }
`;

function createShader(gl: WebGLRenderingContext, type: number, source: string): WebGLShader | null {
  const shader = gl.createShader(type);
  if (!shader) return null;
  gl.shaderSource(shader, source);
  gl.compileShader(shader);
  if (!gl.getShaderParameter(shader, gl.COMPILE_STATUS)) {
    console.warn('Shader compile error:', gl.getShaderInfoLog(shader));
    gl.deleteShader(shader);
    return null;
  }
  return shader;
}

export const CameraRendererGL: React.FC<CameraRendererGLProps> = ({
  videoElement,
  splitScreen,
  splitMode,
  fisheyeEnabled,
  fisheyeIntensity,
}) => {
  const canvasRef = useRef<HTMLCanvasElement | null>(null);
  const glRef = useRef<WebGLRenderingContext | null>(null);
  const textureRef = useRef<WebGLTexture | null>(null);
  const programRef = useRef<WebGLProgram | null>(null);
  const uniformsRef = useRef<{
    u_image: WebGLUniformLocation | null;
    u_splitScreen: WebGLUniformLocation | null;
    u_splitMode: WebGLUniformLocation | null;
    u_fisheye: WebGLUniformLocation | null;
    u_intensity: WebGLUniformLocation | null;
    u_resolution: WebGLUniformLocation | null;
  } | null>(null);

  // Initialize WebGL
  useEffect(() => {
    const canvas = canvasRef.current;
    if (!canvas) return;

    const gl = canvas.getContext('webgl', {
      alpha: true,
      antialias: false,
      depth: false,
      preserveDrawingBuffer: false,
    });
    if (!gl) return;
    glRef.current = gl;

    const vs = createShader(gl, gl.VERTEX_SHADER, VS_SOURCE);
    const fs = createShader(gl, gl.FRAGMENT_SHADER, FS_SOURCE);
    if (!vs || !fs) return;

    const program = gl.createProgram();
    if (!program) return;
    gl.attachShader(program, vs);
    gl.attachShader(program, fs);
    gl.linkProgram(program);

    if (!gl.getProgramParameter(program, gl.LINK_STATUS)) {
      console.warn('Program link error:', gl.getProgramInfoLog(program));
      return;
    }

    programRef.current = program;
    gl.useProgram(program);

    // Quad geometry: positions [-1, 1] and texCoords [0, 1]
    const vertices = new Float32Array([
      -1, -1, 0, 1,
       1, -1, 1, 1,
      -1,  1, 0, 0,
      -1,  1, 0, 0,
       1, -1, 1, 1,
       1,  1, 1, 0,
    ]);

    const vbo = gl.createBuffer();
    gl.bindBuffer(gl.ARRAY_BUFFER, vbo);
    gl.bufferData(gl.ARRAY_BUFFER, vertices, gl.STATIC_DRAW);

    const aPos = gl.getAttribLocation(program, 'a_position');
    const aTex = gl.getAttribLocation(program, 'a_texCoord');

    gl.enableVertexAttribArray(aPos);
    gl.vertexAttribPointer(aPos, 2, gl.FLOAT, false, 16, 0);

    gl.enableVertexAttribArray(aTex);
    gl.vertexAttribPointer(aTex, 2, gl.FLOAT, false, 16, 8);

    // Create Video Texture
    const texture = gl.createTexture();
    gl.bindTexture(gl.TEXTURE_2D, texture);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
    textureRef.current = texture;

    uniformsRef.current = {
      u_image: gl.getUniformLocation(program, 'u_image'),
      u_splitScreen: gl.getUniformLocation(program, 'u_splitScreen'),
      u_splitMode: gl.getUniformLocation(program, 'u_splitMode'),
      u_fisheye: gl.getUniformLocation(program, 'u_fisheye'),
      u_intensity: gl.getUniformLocation(program, 'u_intensity'),
      u_resolution: gl.getUniformLocation(program, 'u_resolution'),
    };

    return () => {
      if (texture) gl.deleteTexture(texture);
      if (program) gl.deleteProgram(program);
    };
  }, []);

  // Continuous 60fps render loop
  useEffect(() => {
    let animId: number;

    const render = () => {
      const gl = glRef.current;
      const canvas = canvasRef.current;
      const video = videoElement;
      const program = programRef.current;
      const uniforms = uniformsRef.current;

      if (gl && canvas && program && uniforms && video && video.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA) {
        // Resize canvas to client display size if needed
        const displayWidth = window.innerWidth;
        const displayHeight = window.innerHeight;

        if (canvas.width !== displayWidth || canvas.height !== displayHeight) {
          canvas.width = displayWidth;
          canvas.height = displayHeight;
          gl.viewport(0, 0, displayWidth, displayHeight);
        }

        gl.useProgram(program);

        // Upload new video frame into GPU texture
        gl.activeTexture(gl.TEXTURE0);
        gl.bindTexture(gl.TEXTURE_2D, textureRef.current);
        try {
          gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, video);
        } catch {
          // Cross-origin or transient frame error
        }

        // Set uniforms
        gl.uniform1i(uniforms.u_image, 0);
        gl.uniform1f(uniforms.u_splitScreen, splitScreen ? 1.0 : 0.0);
        gl.uniform1f(uniforms.u_splitMode, splitMode === 'stereoscopic' ? 1.0 : 0.0);
        gl.uniform1f(uniforms.u_fisheye, fisheyeEnabled ? 1.0 : 0.0);
        gl.uniform1f(uniforms.u_intensity, fisheyeIntensity);
        gl.uniform2f(uniforms.u_resolution, canvas.width, canvas.height);

        // Draw quad
        gl.drawArrays(gl.TRIANGLES, 0, 6);
      }

      animId = requestAnimationFrame(render);
    };

    animId = requestAnimationFrame(render);
    return () => cancelAnimationFrame(animId);
  }, [videoElement, splitScreen, splitMode, fisheyeEnabled, fisheyeIntensity]);

  return (
    <canvas
      ref={canvasRef}
      id="camera-gl-canvas"
      className="absolute inset-0 w-full h-full object-cover pointer-events-none z-0"
    />
  );
};
