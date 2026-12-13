// Cria o projeto iOS (se não existir) e aplica: tela deitada, tela cheia, ícone e o botão de gamepad (voltar).
import { execSync } from 'node:child_process';
import { existsSync, readFileSync, writeFileSync, copyFileSync, appendFileSync } from 'node:fs';
import { join, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
if (!existsSync(join(root, 'ios'))) execSync('npx cap add ios', { cwd: root, stdio: 'inherit' });
const app = join(root, 'ios/App/App');
const SHIM = JSON.stringify(readFileSync(join(root, 'scripts/gamepad-shim.js'), 'utf8'));

// Ícone 1024x1024 (sem transparência)
copyFileSync(join(root, 'icons/ios-1024.png'), join(app, 'Assets.xcassets/AppIcon.appiconset/AppIcon-512@2x.png'));

// Info.plist: só deitado
const plistPath = join(app, 'Info.plist');
let p = readFileSync(plistPath, 'utf8');
const land = (extra) => `<array>${extra}
		<string>UIInterfaceOrientationLandscapeLeft</string>
		<string>UIInterfaceOrientationLandscapeRight</string>
	</array>`;
p = p.replace(/(<key>UISupportedInterfaceOrientations(?:~ipad)?<\/key>\s*)<array>[\s\S]*?<\/array>/g, (_m, k) => k + land(''));
if (!p.includes('UIRequiresFullScreen')) p = p.replace('</dict>\n</plist>', '\t<key>UIRequiresFullScreen</key>\n\t<true/>\n</dict>\n</plist>');
writeFileSync(plistPath, p);

// Tela principal usa a nossa subclasse (botão de voltar)
const sbPath = join(app, 'Base.lproj/Main.storyboard');
let sb = readFileSync(sbPath, 'utf8');
sb = sb.replace('customClass="CAPBridgeViewController" customModule="Capacitor"', 'customClass="MainViewController" customModule="App"');
if (!sb.includes('MainViewController')) { console.error('Storyboard não foi alterado'); process.exit(1); }
writeFileSync(sbPath, sb);

const adPath = join(app, 'AppDelegate.swift');
let ad = readFileSync(adPath, 'utf8');
if (!ad.includes('class MainViewController')) {
  ad += `

// ---- Tela do jogo + único botão (gamepad) no canto inferior direito que funciona como "voltar" (botão B de um gamepad virtual) ----
class MainViewController: CAPBridgeViewController {
    private let pad = UIButton(type: .custom)
    private var timer: Timer?

    override var prefersStatusBarHidden: Bool { true }
    override var prefersHomeIndicatorAutoHidden: Bool { true }
    override var supportedInterfaceOrientations: UIInterfaceOrientationMask { .landscape }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .black
        pad.setTitle("\\u{1F3AE}", for: .normal)
        pad.titleLabel?.font = UIFont.systemFont(ofSize: 28)
        pad.backgroundColor = UIColor(white: 0.08, alpha: 0.6)
        pad.layer.cornerRadius = 30
        pad.layer.borderWidth = 2
        pad.layer.borderColor = UIColor(red: 0.96, green: 0.65, blue: 0.14, alpha: 0.8).cgColor
        pad.isHidden = true
        pad.translatesAutoresizingMaskIntoConstraints = false
        pad.addTarget(self, action: #selector(sendBack), for: .touchUpInside)
        view.addSubview(pad)
        NSLayoutConstraint.activate([
            pad.widthAnchor.constraint(equalToConstant: 60),
            pad.heightAnchor.constraint(equalToConstant: 60),
            pad.trailingAnchor.constraint(equalTo: view.safeAreaLayoutGuide.trailingAnchor, constant: -20),
            pad.bottomAnchor.constraint(equalTo: view.safeAreaLayoutGuide.bottomAnchor, constant: -20),
        ])
        // só aparece depois da intro, quando o jogo abre
        timer = Timer.scheduledTimer(withTimeInterval: 0.5, repeats: true) { [weak self] _ in
            guard let self = self else { return }
            let host = self.webView?.url?.host ?? ""
            self.pad.isHidden = !host.hasSuffix("thediaryofchris.net")
            if !self.pad.isHidden {
                self.view.bringSubviewToFront(self.pad)
                self.webView?.evaluateJavaScript(self.shim, completionHandler: nil)
            }
        }
    }

    private let shim = ${SHIM}

    @objc private func sendBack() {
        // animação de clique
        pad.layer.removeAllAnimations()
        let flash = UIColor(red: 0.96, green: 0.65, blue: 0.14, alpha: 0.9)
        pad.backgroundColor = flash
        UIView.animate(withDuration: 0.07, animations: { self.pad.transform = CGAffineTransform(scaleX: 0.78, y: 0.78) }) { _ in
            UIView.animate(withDuration: 0.3, delay: 0, usingSpringWithDamping: 0.4, initialSpringVelocity: 8, options: [], animations: {
                self.pad.transform = .identity
                self.pad.backgroundColor = UIColor(white: 0.08, alpha: 0.6)
            }, completion: nil)
        }
        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
        // aperta o B (voltar) do gamepad virtual que o site enxerga como controle conectado
        webView?.evaluateJavaScript(shim + ";window.__gh3pad.press(1,200);", completionHandler: nil)
    }
}
`;
  writeFileSync(adPath, ad);
}
console.log('iOS configurado.');
