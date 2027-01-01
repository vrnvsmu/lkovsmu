import UIKit
import WebKit
import EventKitUI
import EventKit

@main
final class App: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        let w = UIWindow(frame: UIScreen.main.bounds)
        w.rootViewController = Cabinet()
        w.makeKeyAndVisible()
        window = w
        return true
    }
}

private final class LoginTransport: NSObject, URLSessionTaskDelegate {
    func urlSession(_ session: URLSession, task: URLSessionTask,
                    willPerformHTTPRedirection response: HTTPURLResponse,
                    newRequest request: URLRequest,
                    completionHandler: @escaping (URLRequest?) -> Void) {
        // Never replay credentials on a redirect. Verify the session via /user/profile.
        completionHandler(nil)
    }
}

final class Cabinet: UIViewController, WKNavigationDelegate, WKScriptMessageHandlerWithReply, EKEventEditViewDelegate {
    private var insecure = false
    private var origin: String { insecure ? "http://lko.vrngmu.ru" : "https://lko.vrngmu.ru" }
    private let securePortal: WKWebView = {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = WKWebsiteDataStore(forIdentifier: UUID(uuidString: "6B289B15-7C40-43D9-90E6-577B05D58FA9")!)
        return WKWebView(frame: .zero, configuration: config)
    }()
    private lazy var temporaryPortal: WKWebView = {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        let web = WKWebView(frame: .zero, configuration: config)
        web.navigationDelegate = self
        return web
    }()
    private var portal: WKWebView { insecure ? temporaryPortal : securePortal }
    private let local = WKWebView()
    private let store = EKEventStore()
    private var signingIn = false
    private var restoring = false
    private var site: UINavigationController?
    private let pages = ["user/profile", "dashboard", "student/book/list", "student/orders",
                         "journal","journal/rating","services/my/requests","schedule/groups/list","schedule/teachers/list"]
    private let posts = ["journal/get", "livewire/message/schedule-group-main",
                         "livewire/message/schedule-teacher-main","livewire/message/journal-grid"]

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground
        local.configuration.userContentController.addScriptMessageHandler(self, contentWorld: .page, name: "lko")
        local.navigationDelegate = self
        portal.navigationDelegate = self
        local.scrollView.contentInsetAdjustmentBehavior = .never
        local.scrollView.bounces = false
        local.isOpaque = false
        local.translatesAutoresizingMaskIntoConstraints = false
        view.addSubview(local)
        NSLayoutConstraint.activate([local.leadingAnchor.constraint(equalTo: view.leadingAnchor),
            local.trailingAnchor.constraint(equalTo: view.trailingAnchor),
            local.topAnchor.constraint(equalTo: view.topAnchor), local.bottomAnchor.constraint(equalTo: view.bottomAnchor)])
        if let page = Bundle.main.url(forResource: "index", withExtension: "html", subdirectory: "web") {
            local.loadFileURL(page, allowingReadAccessTo: page.deletingLastPathComponent())
        }
    }

    private func allowed(_ url: URL?) -> Bool {
        guard let u = url else { return false }
        return u.scheme == (insecure ? "http" : "https") && u.host == "lko.vrngmu.ru" && (u.port == nil || u.port == (insecure ? 80 : 443))
    }

    func webView(_ view: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        let url = action.request.url
        let permitted = view === portal ? allowed(url) :
            (url?.isFileURL == true && url?.lastPathComponent == "index.html")
        decisionHandler(permitted ? .allow : .cancel)
    }

    private func visit(_ path: String) {
        var request = URLRequest(url: URL(string: origin + "/" + path)!)
        request.cachePolicy = .reloadIgnoringLocalCacheData
        request.timeoutInterval = 20
        portal.load(request)
    }

    private func displayPortal() {
        guard site == nil else { return }
        let root = UIViewController()
        root.title = "lko.vrngmu.ru"
        root.view = portal
        root.navigationItem.rightBarButtonItem = UIBarButtonItem(barButtonSystemItem: .done, target: self, action: #selector(closeSite))
        root.navigationItem.leftBarButtonItem = UIBarButtonItem(barButtonSystemItem: .refresh, target: self, action: #selector(reloadSite))
        let nav = UINavigationController(rootViewController: root)
        nav.isModalInPresentation = true
        site = nav
        present(nav, animated: true)
    }

    @objc private func reloadSite() { portal.reload() }
    @objc private func closeSite() {
        let returning = site != nil && !signingIn
        site?.dismiss(animated: true)
        site = nil
        if signingIn { local.evaluateJavaScript("connectionFailed()") }
        signingIn = false
        restoring = false
        if returning { local.evaluateJavaScript("checkAccount()") }
    }

    private func closeSiteAfterLogin() {
        signingIn = false
        restoring = false
        site?.dismiss(animated: true)
        site = nil
    }

    func webView(_ view: WKWebView, didFinish navigation: WKNavigation!) {
        if view === local {
            #if DEBUG
            if ProcessInfo.processInfo.arguments.contains("--preview") {
                local.callAsyncJavaScript("""
                    const form = document.querySelector("#signin")
                    if (!form || !form.querySelector("input[type=password]") || form.checkValidity()) throw Error("Login UI")
                    if (!form.querySelector('[data-http]')) throw Error("HTTP option")
                    demo()
                    const testWidth = async width => {
                        document.documentElement.style.width=width+'px'
                        const first=document.querySelector('.info strong')
                        first.textContent='Практика по получению профессиональных умений и навыков диагностического профиля'
                        verify(first.clientHeight<=58)
                        verify(document.querySelector('main').scrollWidth<=width)
                        verify([...document.querySelectorAll('.card')].every(c=>c.clientHeight===document.querySelector('.card').clientHeight))
                        document.documentElement.style.width=''
                    }
                    const tap = a => document.querySelector('[data-a="' + a + '"]').click()
                    const verify = ok => { if (!ok) throw Error('UI check failed') }
                    verify(document.querySelector('.hint'))
                    const attendance = journalRows({lessons:[{items:{'2027-01-03':[
                        {marks:[],absent:'Н'}, {marks:[],absent:false},
                        {marks:[{mark_value_standard:'4'}],absent:''}
                    ]}}]}, '2027-01')
                    verify(attendance[0].marks.map(m=>m.value).join(',')==='Н,4')
                    tap('layout:1')
                    verify(document.querySelector('.lower .dock'))
                    tap('tip:1')
                    tap('tip:2')
                    verify(document.querySelector('.calendar.full'))
                    tap('tip:5')
                    tap('tab:2')
                    tap('layout:0')
                    tap('tab:0')
                    verify(document.querySelectorAll('.card').length===3)
                    verify(document.querySelector('.absent'))
                    verify(!document.querySelector('[data-a="add"]'))
                    if (innerWidth<740) {
                        await testWidth(375)
                        await testWidth(430)
                    } else {
                        verify(document.querySelector('.tools').getBoundingClientRect().right <= document.querySelector('.lessons').getBoundingClientRect().left)
                    }
                    tap('lesson:2')
                    verify(document.querySelectorAll('dialog .grade').length===4)
                    tap('close')
                    tap('mode:30')
                    tap('edit')
                    const date = document.querySelector('.date')
                    date.click()
                    verify(document.querySelector('.marked'))
                    tap('edit')
                    tap('tab:1')
                    tap('rating')
                    tap('result:0')
                    verify(document.querySelector('dialog[open]'))
                    tap('close')
                    tap('book:1')
                    tap('exam:0')
                    tap('close')
                    tap('tab:2')
                    tap('theme:dark')
                    tap('theme:light')
                    tap('tab:0')
                    tap('mode:1')
                    if(innerWidth>=740)tap('mode:30')
                    tap('today')
                    verify(document.body.scrollWidth <= window.innerWidth)
                    return true
                    """, arguments: [:], in: nil, in: .page) { result in
                    if case .success(let value) = result, value as? Bool == true {
                        try? "ok".write(to: FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("smoke.txt"), atomically: true, encoding: .utf8)
                    } else {
                        print("Preview failed: ",result)
                        self.local.evaluateJavaScript("document.body.innerText='Preview failed'")
                    }
                }
                return
            }
            #endif
            if UserDefaults.standard.bool(forKey: "restore") {
                signingIn = true
                restoring = true
                local.evaluateJavaScript("restoringSession()")
                visit("user/profile")
            }
            return
        }
        guard view === portal, signingIn, allowed(view.url) else { return }
        view.evaluateJavaScript("!!document.querySelector('input[type=password]') || location.pathname === '/login'") { [weak self] value, error in
            guard let self = self, self.signingIn else { return }
            if value as? Bool != false || error != nil {
                self.closeSite()
                return
            }
            self.closeSiteAfterLogin()
            self.local.evaluateJavaScript("connected()")
        }
    }

    func webView(_ view: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) {
        handlePortalFailure(view, error)
    }

    func webView(_ view: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        handlePortalFailure(view, error)
    }

    private func handlePortalFailure(_ view: WKWebView, _ error: Error) {
        let detail = error as NSError
        guard view === portal,
              !(detail.domain == NSURLErrorDomain && detail.code == NSURLErrorCancelled) else { return }
        if signingIn {
            signingIn = false
            restoring = false
            local.evaluateJavaScript("login('Не удалось загрузить профиль (\(detail.code)). Проверьте подключение.')")
        } else { closeSite() }
    }

    private func confirmHTTP() async -> Bool {
        guard presentedViewController == nil else { return false }
        return await withCheckedContinuation { result in
            let alert = UIAlertController(title: "Войти без шифрования?",
                message: "При подключении к lko.vrngmu.ru по HTTP можно перехватить пароль, сеанс и данные кабинета или изменить ответы сервера. Безопаснее дождаться восстановления HTTPS. Этот сеанс не сохранится после закрытия приложения.",
                preferredStyle: .alert)
            alert.addAction(UIAlertAction(title: "Отмена", style: .cancel) { _ in result.resume(returning: false) })
            alert.addAction(UIAlertAction(title: "Войти по HTTP", style: .destructive) { _ in result.resume(returning: true) })
            present(alert, animated: true)
        }
    }

    private func authenticate(_ login: String, _ password: String) async -> String {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 20
        config.timeoutIntervalForResource = 35
        config.urlCache = nil
        let client = URLSession(configuration: config, delegate: LoginTransport(), delegateQueue: nil)
        defer { client.invalidateAndCancel() }
        let url = URL(string: origin + "/login")!
        do {
            let (page, response) = try await client.data(from: url)
            guard (response as? HTTPURLResponse)?.statusCode == 200,
                  let html = String(data: page, encoding: .utf8),
                  let token = try await local.callAsyncJavaScript("""
                    const doc = new DOMParser().parseFromString(html, 'text/html')
                    return doc.querySelector('input[name="_token"]')?.value ||
                           doc.querySelector('meta[name="csrf-token"]')?.content || ''
                    """, arguments: ["html":html], in: nil, in: .defaultClient) as? String,
                  !token.isEmpty else { return "Сервер ВГМУ не вернул форму входа." }
            var post = URLRequest(url: url)
            post.httpMethod = "POST"
            post.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
            post.setValue(origin, forHTTPHeaderField: "Origin")
            post.setValue(url.absoluteString, forHTTPHeaderField: "Referer")
            let safe = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")
            let fields = [("_token",token), ("login",login), ("password",password)]
            post.httpBody = Data(fields.map { $0.0 + "=" + ($0.1.addingPercentEncoding(withAllowedCharacters: safe) ?? "") }.joined(separator: "&").utf8)
            let (_, result) = try await client.data(for: post)
            let status = (result as? HTTPURLResponse)?.statusCode ?? 0
            if status == 419 { return "Сеанс истёк. Повторите вход." }
            if status == 429 { return "Слишком много попыток. Попробуйте позже." }
            guard [200,302,303].contains(status) else { return "Ошибка входа ВГМУ (\(status))." }
            let profile = URL(string: origin + "/user/profile")!
            let (_, check) = try await client.data(from: profile)
            guard (check as? HTTPURLResponse)?.statusCode == 200 else {
                return "Вход не подтверждён. Проверьте логин и пароль."
            }
            let store = portal.configuration.websiteDataStore.httpCookieStore
            for old in await store.allCookies() { await store.deleteCookie(old) }
            for cookie in client.configuration.httpCookieStorage?.cookies(for: profile) ?? [] {
                await store.setCookie(cookie)
            }
            return ""
        } catch {
            return "ВГМУ недоступен по \(insecure ? "HTTP" : "HTTPS") (\((error as NSError).code))."
        }
    }

    // Only the bundled UI owns this bridge.
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage,
                               replyHandler: @escaping (Any?, String?) -> Void) {
        guard message.webView === local, message.frameInfo.isMainFrame,
              local.url?.isFileURL == true, let data = message.body as? [String:Any],
              let op = data["op"] as? String else { replyHandler(nil,"Недоступно"); return }
        let path = data["path"] as? String ?? ""
        switch op {
        case "login":
            guard !signingIn, site == nil, let login = data["login"] as? String,
                  let password = data["password"] as? String, !login.isEmpty, !password.isEmpty
            else { replyHandler("Проверьте данные для входа.", nil); return }
            signingIn = true
            restoring = false
            Task {
                let useHTTP = data["http"] as? Bool == true
                if useHTTP {
                    guard await confirmHTTP() else {
                        signingIn = false
                        replyHandler("Вход по HTTP отменён.", nil)
                        return
                    }
                }
                insecure = useHTTP
                UserDefaults.standard.removeObject(forKey: "restore")
                let error = await authenticate(login, password)
                replyHandler(error, nil)
                if error.isEmpty { visit("user/profile") }
                else { signingIn = false }
            }
            return
        case "remember":
            if !insecure { UserDefaults.standard.set(true, forKey: "restore") }
        case "logout":
            signingIn = false
            restoring = false
            portal.stopLoading()
            UserDefaults.standard.removeObject(forKey: "restore")
            portal.configuration.websiteDataStore.removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince: .distantPast) {
                replyHandler(true,nil)
            }
            return
        case "site" where pages.contains(path):
            displayPortal()
            visit(path)
        case "request" where pages.contains(path) || posts.contains(path):
            guard allowed(portal.url) else { replyHandler(nil,"Войдите снова"); return }
            let body = posts.contains(path) ? data["body"] as? String ?? "" : ""
            portal.callAsyncJavaScript("""
              const headers = {}
              if (body) {
                headers['Content-Type']='application/json'
                headers['X-CSRF-TOKEN']=document.querySelector('meta[name=csrf-token]')?.content || ''
                headers['Accept']='application/json'
                if (path.startsWith('livewire/')) {
                  headers['X-Livewire']='true'
                  headers['X-Requested-With']='XMLHttpRequest'
                }
              }
              const abort=new AbortController(), timer=setTimeout(()=>abort.abort(),25000)
              try {
                const r=await fetch('/'+path,{method:body?'POST':'GET',body:body||undefined,
                    credentials:'same-origin',mode:'same-origin',headers,cache:'no-store',signal:abort.signal})
                if (new URL(r.url).pathname==='/login'||[401,419].includes(r.status)) return 'SESSION_EXPIRED'
                if(!r.ok) throw Error()
                return await r.text()
              } finally { clearTimeout(timer) }
              """, arguments:["path":path,"body":body], in:nil, in:.defaultClient) { result in
                switch result {
                case .success(let value): replyHandler(value,nil)
                case .failure: replyHandler(nil,"ЛКО не ответил. Повторите запрос.")
                }
            }
            return
        case "theme":
            let theme = data["value"] as? String
            overrideUserInterfaceStyle = theme == "dark" ? .dark : theme == "light" ? .light : .unspecified
        case "tick":
            UISelectionFeedbackGenerator().selectionChanged()
        case "calendar":
            guard let start = data["start"] as? Double, let finish = data["end"] as? Double, finish > start else {
                replyHandler(nil,"Не указано время"); return
            }
            let event = EKEvent(eventStore: store)
            event.title = data["title"] as? String
            event.location = data["location"] as? String
            event.notes = data["note"] as? String
            event.startDate = Date(timeIntervalSince1970: start / 1000)
            event.endDate = Date(timeIntervalSince1970: finish / 1000)
            event.timeZone = TimeZone(identifier:"Europe/Moscow")
            event.addAlarm(EKAlarm(relativeOffset: -900))
            let editor = EKEventEditViewController()
            editor.eventStore = store
            editor.event = event
            editor.editViewDelegate = self
            present(editor, animated: true)
        default: replyHandler(nil,"Неизвестная команда"); return
        }
        replyHandler(true,nil)
    }

    func eventEditViewController(_ controller: EKEventEditViewController, didCompleteWith action: EKEventEditViewAction) {
        controller.dismiss(animated:true)
    }
}
