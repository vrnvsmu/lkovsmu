import CryptoKit
import UIKit
import Security
import BackgroundTasks
import UserNotifications

private struct SavedPortal: Codable {
    let login: String
    let password: String
    let cookies: [String:String]
    private static var query: [String:Any] {
        [kSecClass as String:kSecClassGenericPassword,
         kSecAttrService as String:(Bundle.main.bundleIdentifier ?? "LKO")+".portal",
         kSecAttrAccount as String:"active"]
    }
    static func read() -> SavedPortal? {
        var request = query
        request[kSecReturnData as String] = true
        var item: CFTypeRef?
        guard SecItemCopyMatching(request as CFDictionary, &item) == errSecSuccess,
              let data = item as? Data else { return nil }
        return try? JSONDecoder().decode(Self.self, from: data)
    }
    static func clear() {
        SecItemDelete(query as CFDictionary)
    }
    func save() -> Bool {
        guard let data = try? JSONEncoder().encode(self) else { return false }
        let attrs: [String:Any] = [kSecValueData as String:data,
            kSecAttrAccessible as String:kSecAttrAccessibleWhenUnlockedThisDeviceOnly]
        let result = SecItemUpdate(Self.query as CFDictionary, attrs as CFDictionary)
        if result == errSecSuccess { return true }
        guard result == errSecItemNotFound else { return false }
        return SecItemAdd(Self.query.merging(attrs) { _,rhs in rhs } as CFDictionary,nil) == errSecSuccess
    }
}
import WebKit
import EventKitUI
import EventKit

@main
final class App: UIResponder, UIApplicationDelegate {
    var window: UIWindow?
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        BGTaskScheduler.shared.register(forTaskWithIdentifier: Cabinet.refreshID, using: .main) { [weak self] task in
            guard let cabinet = self?.window?.rootViewController as? Cabinet else {
                task.setTaskCompleted(success:false)
                return
            }
            cabinet.refreshGrades(task)
        }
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
        // Follow only reads within the portal. Never replay a credential POST.
        guard task.originalRequest?.httpMethod == "GET", request.httpMethod == "GET",
              let url = request.url, url.scheme == "http", url.host == "lko.vrngmu.ru",
              url.user == nil, url.password == nil, (url.port ?? 80) == 80 else {
            completionHandler(nil)
            return
        }
        completionHandler(request)
    }
}

final class Cabinet: UIViewController, WKNavigationDelegate, WKScriptMessageHandlerWithReply, EKEventEditViewDelegate {
    private let origin = "http://lko.vrngmu.ru"
    private let portal: WKWebView = {
        let config = WKWebViewConfiguration()
        config.websiteDataStore = .nonPersistent()
        return WKWebView(frame: .zero, configuration: config)
    }()
    private let local = WKWebView()
    private let store = EKEventStore()
    private let selectionFeedback = UISelectionFeedbackGenerator()
    static let refreshID = "ru.vrngmu.lko.gradeRefresh"
    private var gradeTask: BGTask?
    private func scheduleGrades(_ enabled:Bool) {
        UserDefaults.standard.set(enabled,forKey:"gradeRefresh")
        BGTaskScheduler.shared.cancel(taskRequestWithIdentifier:Self.refreshID)
        guard enabled else { return }
        let request = BGAppRefreshTaskRequest(identifier:Self.refreshID)
        request.earliestBeginDate = Date(timeIntervalSinceNow:900)
        try? BGTaskScheduler.shared.submit(request)
    }
    private func finishGrades(_ task:BGTask, _ ok:Bool) {
        guard gradeTask === task else { return }
        gradeTask = nil
        task.setTaskCompleted(success:ok)
    }
    func refreshGrades(_ task:BGTask) {
        let enabled = UserDefaults.standard.bool(forKey:"gradeRefresh")
        scheduleGrades(enabled)
        guard enabled, SavedPortal.read() != nil else { task.setTaskCompleted(success:false); return }
        gradeTask = task
        task.expirationHandler = { [weak self,weak task] in
            DispatchQueue.main.async {
                if let task = task { self?.finishGrades(task,false) }
            }
        }
        Task {
            for _ in 0..<18 {
                guard gradeTask === task else { return }
                if !signingIn && allowed(portal.url) && !local.isLoading {
                    let result = try? await local.callAsyncJavaScript("return await checkGrades()",arguments:[:],in:nil,in:.page)
                    if result as? Bool == true { finishGrades(task,true); return }
                }
                try? await Task.sleep(nanoseconds:1_000_000_000)
            }
            finishGrades(task,false)
        }
    }

    private var signingIn = false
    private var fallback: SavedPortal?
    private func persist(_ login: String, _ password: String) async -> Bool {
        let cookies = await portal.configuration.websiteDataStore.httpCookieStore.allCookies()
        var values: [String:String] = [:]
        for c in cookies where !c.isSecure && c.path == "/" && c.domain.trimmingCharacters(in: CharacterSet(charactersIn:".")) == "lko.vrngmu.ru" {
            values[c.name] = c.value
        }
        return SavedPortal(login:login,password:password,cookies:values).save()
    }
    private func restoreAccount() {
        guard !signingIn, let account = SavedPortal.read() else { return }
        signingIn = true
        local.evaluateJavaScript("showOpening()")
        Task {
            if account.cookies.isEmpty { await renew(account); return }
            fallback = account
            let store = portal.configuration.websiteDataStore.httpCookieStore
            for (name,value) in account.cookies {
                if let cookie = HTTPCookie(properties:[.name:name,.value:value,.path:"/",.domain:"lko.vrngmu.ru"]) {
                    await store.setCookie(cookie)
                }
            }
            visit("user/profile")
        }
    }
    private func renew(_ account: SavedPortal) async {
        fallback = nil
        let error = await authenticate(account.login,account.password)
        if error.isEmpty {
            _ = await persist(account.login,account.password)
            visit("user/profile")
        } else {
            signingIn = false
            local.callAsyncJavaScript("restoreFailed(message)", arguments:["message":error], in:nil, in:.page, completionHandler:nil)
        }
    }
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
        return u.scheme == "http" && u.host == "lko.vrngmu.ru" && (u.port == nil || u.port == 80)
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
        if returning { local.evaluateJavaScript("checkAccount()") }
    }

    private func closeSiteAfterLogin() {
        signingIn = false
        site?.dismiss(animated: true)
        site = nil
    }

    func webView(_ view: WKWebView, didFinish navigation: WKNavigation!) {
        if view === local {
            #if DEBUG
            if ProcessInfo.processInfo.arguments.contains("--preview") {
                Task {
                    let field = formToken("<form><input value='test' name='_token'><input name=password></form>")
                    let meta = formToken("<meta content='backup' name='csrf-token'>")
                    let empty = formToken("<html></html>")
                    let docs = FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0]
                    let summary = "Fixtures: field=\(field), meta=\(meta), empty=\(empty)"
                    try? summary.write(to: docs.appendingPathComponent("parser.txt"), atomically: true, encoding: .utf8)
                    guard field == "test", meta == "backup", empty == "" else {
                        try? summary.write(to: docs.appendingPathComponent("failure.txt"), atomically: true, encoding: .utf8)
                        return
                    }
                    runPreview()
                }
                return
            }
            #endif
            restoreAccount()
            return
        }
        finishPortal(view)
    }

    #if DEBUG
    private func runPreview() {
                local.callAsyncJavaScript("""
                    const form = document.querySelector("#signin")
                    if (!form || !form.querySelector("input[type=password]") || form.checkValidity()) throw Error("Login UI")
                    if (form.querySelectorAll('button').length !== 1 || form.querySelector('button').textContent !== 'Войти') throw Error("Login button")
                    if (!form.querySelector('#remember').checked) throw Error('Remember option')
                    const archiveEntry={request:{url:'http://lko.vrngmu.ru/student/orders'},response:{status:200,content:{text:'<table><tr><td>01.01</td><td>1</td><td>Тест</td></tr></table>'}}}
                    if(readArchive([archiveEntry])[0].rows[0][0]!=='Тест')throw Error('Offline orders')
                    demo()
                    const testWidth = async width => {
                        document.documentElement.style.width=width+'px'
                        const first=document.querySelector('.info strong')
                        first.textContent='Практика по получению профессиональных умений и навыков диагностического профиля'
                        verify(first.scrollHeight<=first.clientHeight+1)
                        verify(document.querySelector('main').scrollWidth<=width)
                        verify([...document.querySelectorAll('.card')].every(c=>c.scrollHeight<=c.clientHeight+1))
                        document.documentElement.style.width=''
                    }
                    const tap = a => document.querySelector('[data-a="' + a + '"]').click()
                    let checkNumber=0
                    const verify = ok => {
                        checkNumber++
                        if(!ok)throw Error('UI check '+checkNumber+' failed, mode='+s.mode+', tab='+s.tab+', filter='+s.filter+', width='+innerWidth+', origin='+new Error().stack)
                    }
                    verify(document.querySelector('.hint'))
                    const attendance = journalRows({lessons:[{items:{'2027-01-03':[
                        {marks:[],absent:'Н'}, {marks:[],absent:false},
                        {marks:[{mark_value_standard:'4'}],absent:''}
                    ]}}]}, '2027-01')
                    verify(attendance[0].marks.map(m=>m.value).join(',')==='Н,4')
                    const fixture={lessons:[{title:'Предмет',items:{
                        '2026-12-28':[{absent:'H',marks:[{mark_value_standard:4}]}],
                        '2027-01-03':[{absent:'H',marks:[]}],
                        '2027-01-04':[{absent:'H',marks:[{mark_value_standard:'H'}]}]
                    }},{title:'Второй',items:[]}]}
                    const lecture=weekRows({lessons:[{title:'Физика',items:{'2026-12-28':[{id:'x',marks:[]}]}}]},'2026-12-28')[0].cells.get('2026-12-28')
                    const openedLecture=weekRecords(lecture,[{id:'x',start_date:'2026-12-28T00:00:00',subject:'Волны',absent:0,emp_last:'Иванова'}])[0]
                    verify(openedLecture.topic==='Волны'&&openedLecture.start===''&&openedLecture.teacher==='Иванова')
                    verify(calendar([s.day],[{day:s.day,row:{marks:[{value:'4'},{value:'Н'}]}}],true).includes('absenceLine'))
                    const grid=weekRows(fixture,'2026-12-28')
                    verify(grid.length===2 && grid[0].cells.size===2 && grid[1].cells.size===0)
                    verify(grid[0].cells.get('2026-12-28').marks.map(m=>m.value).join(',')==='Н,4')
                    verify(journalRows(fixture,'2027-01').every(r=>r.marks.length===1 && r.marks[0].value==='Н'))
                    verify(journalPayload('week',shift(today(),-7)).numPeriod===-1)
                    const headerCheck=()=>{
                        const top=document.querySelector('.tools header')
                        verify(top.querySelector('.title + .seg + .row [data-a=search]'))
                        verify(!document.querySelector('.dock [data-a="theme:light"]'))
                        verify(top.scrollWidth<=top.clientWidth+1)
                    }
                    headerCheck()
                    verify(getComputedStyle(document.querySelector('.hint')).boxShadow==='none')
                    tap('layout:1')
                    headerCheck()
                    verify(document.querySelector('.lower .dock'))
                    tap('tip:1')
                    tap('tip:2')
                    verify(document.querySelector('.calendar.full'))
                    tap('tip:5')
                    tap('tab:2')
                    tap('me')
                    tap('layout:0')
                    tap('tab:0')
                    verify(document.querySelectorAll('.card').length===3)
                    verify(document.querySelector('.absent'))
                    verify(!document.querySelector('[data-a="task"]') && document.querySelectorAll('footer button').length===3)
                    tap('search')
                    tap('filter:0')
                    const countToday=()=>document.querySelector('[data-a="day:'+today()+'"] sup')?.textContent
                    verify(countToday()==='1' && document.querySelectorAll('.card').length===1)
                    tap('mode:30')
                    verify(countToday()==='1')
                    tap('filter:-1')
                    verify(countToday()==='3')
                    tap('mode:1')
                    tap('target')
                    verify(document.getElementById('lookup').placeholder==='Номер группы')
                    tap('directoryMode:1')
                    verify(document.getElementById('lookup').placeholder==='Фамилия преподавателя')
                    document.querySelector('dialog').close()
                    tap('search')
                    const swipePeriod=(node,dx)=>{
                        for(const [type,step] of [['touchstart',0],['touchmove',.5],['touchend',1]]){
                            const sample={clientX:160+dx*step,clientY:300}
                            const event=new Event(type,{bubbles:true,cancelable:true})
                            Object.assign(event,{touches:step===1?[]:[sample],changedTouches:[sample]})
                            node.dispatchEvent(event)
                        }
                    }
                    swipePeriod(document.querySelector('.card .open'),-110)
                    verify(s.day===shift(today(),1) && !document.querySelector('dialog[open]'))
                    swipePeriod(document.querySelector('.lessons'),110)
                    verify(s.day===today())
                    // The returning column starts one viewport to the left.
                    // Measure its final bounds only after the slide finishes.
                    await Promise.allSettled(document.querySelector('.lessons').getAnimations().map(anim=>anim.finished))
                    if (innerWidth<740) {
                        await testWidth(375)
                        await testWidth(430)
                    } else {
                        verify(document.querySelector('.tools').getBoundingClientRect().right <= document.querySelector('.lessons').getBoundingClientRect().left)
                    }
                    verify(getComputedStyle(document.querySelector('.card')).webkitUserSelect==='none')
                    const before=s.day
                    const stableNav=document.querySelector('nav')
                    const navPointer=(type,x)=>{
                        stableNav.dispatchEvent(new PointerEvent(type,{bubbles:true,pointerId:73,isPrimary:true,clientX:x,clientY:100,button:0}))
                    }
                    const navCenters=()=>Array.from(stableNav.children,el=>{
                        const r=el.getBoundingClientRect()
                        return r.left+r.width/2
                    })
                    const anchors=navCenters()
                    navPointer('pointerdown',anchors[0])
                    navPointer('pointermove',anchors[2])
                    navPointer('pointermove',anchors[1])
                    navPointer('pointerup',anchors[1])
                    verify(s.tab===1)
                    const firstX=stableNav.getBoundingClientRect().left+18
                    navPointer('pointerdown',firstX)
                    navPointer('pointerup',firstX)
                    verify(s.tab===0)
                    function dragDate(grid,offset,cancel=false) {
                        const row=Array.from(grid.children).slice(offset,offset+7)
                        const old=s.day,original=grid.querySelector('.selected')
                        if (row[6]===original) row.reverse()
                        const origin=row[0],end=row[6]
                        const emit=(type,cell)=>{
                            const r=cell.getBoundingClientRect()
                            const sample={clientX:r.left+r.width/2,clientY:r.top+r.height/2}
                            const event=new Event(type,{bubbles:true,cancelable:true})
                            Object.assign(event,{touches:type==='touchend'?[]:[sample],changedTouches:[sample]})
                            origin.dispatchEvent(event)
                            return event.defaultPrevented
                        }
                        verify(getComputedStyle(origin).touchAction==='pan-y')
                        emit('touchstart',origin)
                        verify(emit('touchmove',row[3]))
                        verify(grid.querySelector('.selected')===row[3] && s.day===old)
                        verify(emit('touchmove',end))
                        verify(grid.querySelector('.selected')===end && s.day===old)
                        verify(!document.querySelector('.dragging'))
                        if(cancel){
                            emit('touchcancel',end)
                            verify(grid.querySelector('.selected')===original && s.day===old)
                        }else{
                            verify(emit('touchend',end))
                            verify('day:'+s.day===end.dataset.a && !s.whole)
                        }
                    }
                    const middle=()=>document.querySelectorAll('.weekRail .grid')[1]
                    dragDate(middle(),7,true)
                    dragDate(middle(),7)
                    tap('mode:7')
                    dragDate(middle(),7)
                    verify(s.mode===1)
                    tap('tab:0')
                    verify(s.day===before)
                    const rail=document.querySelector('.weekRail')
                    verify(rail.scrollWidth>=rail.clientWidth*2.9)
                    rail.scrollLeft=rail.clientWidth*2
                    rail.onscroll()
                    await new Promise(resolve=>setTimeout(resolve,350))
                    verify(s.day===before && s.browse===shift(monday(before),7))
                    verify(document.querySelector('nav')===stableNav)
                    tap('move:1')
                    verify(before!==s.day)
                    tap('move:-1')
                    verify(before===s.day)
                    tap('lesson:2')
                    verify(document.querySelectorAll('dialog .grade').length===4)
                    tap('close')
                    tap('mode:30')
                    headerCheck()
                    dragDate(document.querySelector('.full .grid'),14)
                    verify(s.mode===30 && s.day.slice(0,7)===before.slice(0,7))
                    tap('edit')
                    const date = document.querySelector('.date')
                    date.click()
                    verify(document.querySelector('.marked'))
                    tap('edit')
                    tap('tab:1')
                    verify(stableNav===document.querySelector('nav') && stableNav.dataset.tab==='1')
                    verify(!getComputedStyle(stableNav.children[1]).transitionProperty.includes('flex'))
                    tap('journalView:1')
                    verify(document.querySelectorAll('.weekTable thead th').length===8)
                    verify(document.querySelector('.weekTable .absent'))
                    const weekView=document.querySelector('.weekTable')
                    verify(!weekView.querySelector('.ungraded').textContent.trim())
                    verify(weekView.getBoundingClientRect().bottom<=stableNav.getBoundingClientRect().top)
                    verify(examBadge("Зачтено").includes("g5") && examBadge("Не зачтено").includes("g2"))
                    verify(weekView.scrollWidth<=weekView.clientWidth+1)
                    verify(weekView.querySelector(".weekMiss"))
                    const focusDay="weekDay:"+monday(s.weekDate||today())
                    tap(focusDay)
                    verify(document.querySelector(".weekList").textContent.includes("Без оценки"))
                    tap(focusDay)
                    tap('weekCell:0')
                    verify(document.querySelector('dialog[open] .weekRecord'))
                    tap('close')
                    document.querySelector('.weekTable .ungraded').click()
                    verify(document.querySelector('dialog[open]').textContent.includes('Тема лекции'))
                    tap('close')
                    tap('weekStats')
                    verify(document.querySelector('.weekTable tbody th small'))
                    tap('weekStats')
                    tap('weekStep:-1')
                    verify(s.weekDate===shift(today(),-7))
                    tap('weekStep:0')
                    verify(s.weekDate===today())
                    tap('journalView:0')
                    tap('rating')
                    verify(document.querySelector('.ratingToggle span').offsetWidth>=20)
                    tap('subject:0')
                    tap('result:0')
                    verify(document.querySelector('dialog[open]'))
                    tap('close')
                    const sameSubject=document.querySelector('.subject')
                    render()
                    verify(sameSubject===document.querySelector('.subject'))
                    tap('gradeSearch')
                    verify(document.getElementById('subjects'))
                    tap('book:1')
                    const bar=document.querySelector('.termBar')
                    const strip=bar.querySelector('.chips')
                    const sample=strip.lastElementChild
                    for(let i=0;i<5;i++)strip.append(sample.cloneNode(true))
                    document.documentElement.style.fontSize='26px'
                    for(const width of [320,355,390,430]){
                        bar.style.width=width+'px'
                        verify(strip.scrollWidth>strip.clientWidth)
                        verify(bar.scrollWidth<=bar.clientWidth+1)
                        verify([...strip.children].every(el=>el.scrollWidth<=el.clientWidth+1))
                    }
                    document.documentElement.style.fontSize=''
                    bar.style.width=''
                    tap('term:5')
                    verify(bookRows('<div x-show="3-course"><div x-data="open"><table><tr><td>Анатомия</td><td>Экзамен</td><td>72</td><td>2</td><td>12.12</td><td>Отлично</td></tr></table></div></div>')[0].term===5)
                    verify(dashboard('<div wire:initial-data="user-notifications-menu"><div class="overflow-y-auto"><p>Тест</p></div></div>').notices[0]==='Тест')
                    tap('notices')
                    verify(document.querySelector('dialog[open]').textContent.includes('Нет уведомлений'))
                    tap('close')
                    tap('exam:0')
                    tap('close')
                    tap('tab:2')
                    const payload=document.createElement('div')
                    payload.setAttribute('wire:initial-data',JSON.stringify({data:{groupMates:[{full_name:'А',photo_url:'/student.jpg'},{full_name:'Б',photo_url:'/avatar'}]}}))
                    const feedTest=dashboard(payload.outerHTML)
                    verify(feedTest.photos[0].image.endsWith('/student.jpg') && !feedTest.photos[1])
                    tap('feed:1')
                    verify(document.querySelector('.services').textContent.includes('Анна Смирнова'))
                    tap('orders')
                    verify(document.querySelector('dialog[open]'))
                    tap('close')
                    tap('theme:dark')
                    tap('theme:light')
                    tap('tab:0')
                    tap('mode:1')
                    if(innerWidth>=740)tap('mode:30')
                    tap('today')
                    monthSeeds.set('preview',{})
                    await act('refresh')
                    verify(monthSeeds.size===0)
                    verify(document.body.scrollWidth <= window.innerWidth)
                    tap('tab:1');tap('book:0');tap('journalView:1')
                    return true
                    """, arguments: [:], in: nil, in: .page) { result in
                    if case .success(let value) = result, value as? Bool == true {
                        try? "ok".write(to: FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("smoke.txt"), atomically: true, encoding: .utf8)
                    } else {
                        try? String(describing: result).write(to: FileManager.default.urls(for: .documentDirectory, in: .userDomainMask)[0].appendingPathComponent("failure.txt"), atomically: true, encoding: .utf8)
                        self.local.evaluateJavaScript("document.title='Preview failed'")
                    }
                }
    }
    #endif

    private func finishPortal(_ view: WKWebView) {
        guard view === portal, signingIn, allowed(view.url) else { return }
        view.evaluateJavaScript("!!document.querySelector('input[type=password]') || location.pathname === '/login'") { [weak self] value, error in
            guard let self = self, self.signingIn else { return }
            if value as? Bool != false || error != nil {
                if let saved = self.fallback { Task { await self.renew(saved) } }
                else { self.closeSite() }
                return
            }
            self.fallback = nil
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
            fallback = nil
            if SavedPortal.read() != nil {
                local.evaluateJavaScript("restoreFailed('Не удалось подключиться к ВГМУ.')")
                return
            }
            local.evaluateJavaScript("login('Не удалось загрузить профиль (\(detail.code)). Проверьте подключение.')")
        } else { closeSite() }
    }

    private func formToken(_ html: String) -> String {
        // Read Laravel's hidden field or meta tag without a WebKit round trip.
        let tags = html.matches(of: #/<(?:input|meta)\b(?:[^>"']|"[^"]*"|'[^']*')*>/#.ignoresCase())
        var fallback = ""
        for tag in tags {
            let raw = String(tag.output)
            var attrs: [String:String] = [:]
            for attr in raw.matches(of: #/\s+([\w:-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>"']+))/#) {
                let key = String(attr.1).lowercased()
                let value = attr.2 ?? attr.3 ?? attr.4 ?? ""
                attrs[key] = String(value).trimmingCharacters(in: .whitespacesAndNewlines)
            }
            if raw.lowercased().hasPrefix("<input"), attrs["name"] == "_token",
               let value = attrs["value"], !value.isEmpty { return value }
            if raw.lowercased().hasPrefix("<meta"), attrs["name"] == "csrf-token",
               let value = attrs["content"], !value.isEmpty { fallback = value }
        }
        return fallback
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
            var get = URLRequest(url: url)
            get.setValue("text/html,application/xhtml+xml", forHTTPHeaderField: "Accept")
            let (page, response) = try await client.data(for: get)
            guard let http = response as? HTTPURLResponse, let finalURL = http.url,
                  allowed(finalURL) else { return "Вход: неожиданный адрес ответа." }
            guard (200...299).contains(http.statusCode) else {
                return "Загрузка формы: HTTP \(http.statusCode). Пароль не отправлялся."
            }
            guard !page.isEmpty else { return "Вход: сервер вернул пустую страницу." }
            let html = String(decoding: page, as: UTF8.self)
            let token = formToken(html)
            guard !token.isEmpty else {
                let kind = html.lowercased().contains("password") ? "Нет поля _token" : "Нет формы входа"
                return "\(kind) · HTTP \(http.statusCode) · \(page.count) байт. Пароль не отправлялся."
            }
            var post = URLRequest(url: url)
            post.httpMethod = "POST"
            post.setValue("application/x-www-form-urlencoded", forHTTPHeaderField: "Content-Type")
            post.setValue(origin, forHTTPHeaderField: "Origin")
            post.setValue(finalURL.absoluteString, forHTTPHeaderField: "Referer")
            let safe = CharacterSet(charactersIn: "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~")
            let fields = [("_token",token), ("login",login), ("password",password)]
            post.httpBody = Data(fields.map { $0.0 + "=" + ($0.1.addingPercentEncoding(withAllowedCharacters: safe) ?? "") }.joined(separator: "&").utf8)
            let (_, result) = try await client.data(for: post)
            let status = (result as? HTTPURLResponse)?.statusCode ?? 0
            if status == 419 { return "Сеанс истёк. Повторите вход." }
            if status == 429 { return "Слишком много попыток. Попробуйте позже." }
            guard [200,301,302,303].contains(status) else { return "Ошибка входа ВГМУ (\(status))." }
            let profile = URL(string: origin + "/user/profile")!
            let (_, check) = try await client.data(from: profile)
            guard let profileResponse = check as? HTTPURLResponse, profileResponse.statusCode == 200,
                  profileResponse.url?.path != "/login" else {
                return "Вход не подтверждён. Проверьте логин и пароль."
            }
            let store = portal.configuration.websiteDataStore.httpCookieStore
            for old in await store.allCookies() { await store.deleteCookie(old) }
            for cookie in client.configuration.httpCookieStorage?.cookies(for: profile) ?? [] {
                await store.setCookie(cookie)
            }
            return ""
        } catch {
            return "ВГМУ недоступен по HTTP (\((error as NSError).code))."
        }
    }

    // Only the bundled UI owns this bridge.
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage,
                               replyHandler: @escaping (Any?, String?) -> Void) {
        guard message.webView === local, message.frameInfo.isMainFrame,
              local.url?.isFileURL == true, let data = message.body as? [String:Any],
              let op = data["op"] as? String else { replyHandler(nil,"Недоступно"); return }
        let path = data["path"] as? String ?? ""
        let newsPath = path.range(of: #"^news/show/[0-9]{1,18}$"#, options: .regularExpression) != nil
        switch op {
        case "retryAccount": restoreAccount()
        case "forgetAccount":
            scheduleGrades(false)
            fallback = nil
            SavedPortal.clear()
        case "login":
            guard !signingIn, site == nil, let login = data["login"] as? String,
                  let password = data["password"] as? String, !login.isEmpty, !password.isEmpty
            else { replyHandler("Проверьте данные для входа.", nil); return }
            signingIn = true
            Task {
                let error = await authenticate(login, password)
                if error.isEmpty {
                    scheduleGrades(false)
                    SavedPortal.clear()
                    if data["remember"] as? Bool == true {
                        let stored = await persist(login,password)
                        if !stored { local.evaluateJavaScript("toast('Не удалось сохранить вход на устройстве')", completionHandler:nil) }
                    }
                }
                replyHandler(error, nil)
                if error.isEmpty { visit("user/profile") }
                else { signingIn = false }
            }
            return
        case "logout":
            scheduleGrades(false)
            signingIn = false
            portal.stopLoading()
            fallback = nil
            SavedPortal.clear()
            portal.configuration.websiteDataStore.removeData(ofTypes: WKWebsiteDataStore.allWebsiteDataTypes(), modifiedSince: .distantPast) {
                replyHandler(true,nil)
            }
            return
        case "newsImage":
            guard allowed(portal.url) else { replyHandler(nil,"Нет сеанса"); return }
            portal.callAsyncJavaScript("""
                const u=new URL(path,location.origin)
                if(u.origin!==location.origin || u.username || u.password) return ''
                const res=await fetch(u,{mode:'same-origin',redirect:'error',signal:AbortSignal.timeout(12000)})
                if(!res.ok || Number(res.headers.get('content-length'))>6000000)return ''
                const blob=await res.blob()
                if(blob.size>6000000 || !['image/jpeg','image/webp','image/png','image/gif'].includes(blob.type))return ''
                const pic=await createImageBitmap(blob)
                const canvas=document.createElement('canvas')
                const scale=Math.min(1,(portrait?160:900)/Math.max(pic.width,pic.height))
                canvas.width=Math.round(pic.width*scale)
                canvas.height=Math.round(pic.height*scale)
                canvas.getContext('2d').drawImage(pic,0,0,canvas.width,canvas.height)
                pic.close()
                return canvas.toDataURL('image/jpeg',0.8)
                """, arguments:["path":path,"portrait":data["portrait"] as? Bool ?? false], in:nil, in:.defaultClient) { result in
                    if case .success(let image) = result { replyHandler(image,nil) }
                    else { replyHandler("",nil) }
                }
            return
        case "site" where pages.contains(path) || newsPath:
            displayPortal()
            visit(path)
        case "request" where pages.contains(path) || posts.contains(path) || newsPath:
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
        case "scheduleGrades": scheduleGrades(data["enabled"] as? Bool == true && SavedPortal.read() != nil)
        case "allowGrades":
            guard SavedPortal.read() != nil else { replyHandler(false,nil); return }
            Task {
                let allowed = try? await UNUserNotificationCenter.current().requestAuthorization(options:[.alert,.sound])
                replyHandler(allowed == true,nil)
            }
            return
        case "gradeChange":
            let content = UNMutableNotificationContent()
            content.title = "ЛКО ВГМУ"
            content.body = "Обновлены оценки. Откройте уведомления в приложении."
            content.sound = .default
            UNUserNotificationCenter.current().add(UNNotificationRequest(identifier:"grades",content:content,trigger:nil),withCompletionHandler:nil)
        case "theme":
            let theme = data["value"] as? String
            overrideUserInterfaceStyle = theme == "dark" ? .dark : theme == "light" ? .light : .unspecified
        case "tick":
            selectionFeedback.selectionChanged()
            selectionFeedback.prepare()
        case "dateCalendars":
            Task { @MainActor in
                do {
                    guard try await store.requestFullAccessToEvents() else {
                        replyHandler(nil,"Разрешите доступ к календарям в настройках iOS"); return
                    }
                    let choices = store.calendars(for:.event).filter {
                        $0.allowsContentModifications && $0.type != .local
                    }.map { ["id":$0.calendarIdentifier,"name":$0.title + " · " + $0.source.title] }
                    replyHandler(choices,nil)
                } catch { replyHandler(nil,"Не удалось открыть календари") }
            }
            return
        case "syncDates":
            do { replyHandler(try syncDates(data),nil) }
            catch { replyHandler(nil,"Проверьте доступ к выбранному календарю") }
            return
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

    // Work only with all-day markers created for this profile in the chosen calendar.
    private func syncDates(_ data: [String:Any]) throws -> [String] {
        guard EKEventStore.authorizationStatus(for: .event) == .fullAccess,
              let id = data["calendar"] as? String, let cal = store.calendar(withIdentifier:id),
              cal.allowsContentModifications, cal.type != .local,
              let number = data["number"] as? String, !number.isEmpty,
              let year = data["year"] as? Int, (1900...2200).contains(year),
              let changes = data["changes"] as? [String:Bool] else { throw URLError(.noPermissionsToReadFile) }
        let digest = SHA256.hash(data: Data(("lko-red-v1|" + number.trimmingCharacters(in:.whitespacesAndNewlines)).utf8))
        let tag = "LKO-RED-" + digest.prefix(12).map { String(format:"%02x",$0) }.joined() + "|"
        let fmt = DateFormatter()
        fmt.locale = Locale(identifier:"en_US_POSIX")
        fmt.calendar = Calendar(identifier:.gregorian)
        fmt.timeZone = .current
        fmt.dateFormat = "yyyy-MM-dd"
        var result = Set<String>()
        let years = Set(changes.keys.compactMap { Int($0.prefix(4)) } + [year])
        for y in years where (1900...2200).contains(y) {
            guard let start = fmt.date(from:"\(y)-01-01"),let end = fmt.date(from:"\(y+1)-01-01") else { continue }
            let query = store.predicateForEvents(withStart:start,end:end,calendars:[cal])
            var events = [String:[EKEvent]]()
            for e in store.events(matching:query) where e.isAllDay && !e.hasRecurrenceRules && e.title == "ЛКО · Важная дата" {
                let key = fmt.string(from:e.startDate)
                guard e.notes?.trimmingCharacters(in:.whitespacesAndNewlines) == tag + key else { continue }
                events[key,default:[]].append(e)
            }
            for (day,on) in changes where day.hasPrefix("\(y)-") {
                guard let date = fmt.date(from:day),fmt.string(from:date) == day else { throw URLError(.badURL) }
                if on && events[day] == nil {
                    let event = EKEvent(eventStore:store)
                    event.calendar = cal
                    event.title = "ЛКО · Важная дата"
                    event.notes = tag + day
                    event.isAllDay = true
                    event.startDate = date
                    event.endDate = Calendar.current.date(byAdding:.day,value:1,to:date)
                    event.availability = .free
                    try store.save(event,span:.thisEvent)
                    events[day] = [event]
                } else if !on {
                    for event in events[day] ?? [] { try store.remove(event,span:.thisEvent) }
                    events.removeValue(forKey:day)
                }
            }
            if y == year { result.formUnion(events.keys) }
        }
        return Array(result)
    }

    func eventEditViewController(_ controller: EKEventEditViewController, didCompleteWith action: EKEventEditViewAction) {
        controller.dismiss(animated:true)
    }
}
