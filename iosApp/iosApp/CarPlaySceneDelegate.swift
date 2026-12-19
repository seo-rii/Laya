import CarPlay
import LayaKit

/// The phone and the car share one engine, including its remote commands and Now Playing metadata.
final class CarPlaySceneDelegate: NSObject, CPTemplateApplicationSceneDelegate, CarPlayHost {
    private weak var controller: CPInterfaceController?
    private var list: CPListTemplate?
    private var session: IosCarPlaySession?

    func templateApplicationScene(
        _ templateApplicationScene: CPTemplateApplicationScene,
        didConnect interfaceController: CPInterfaceController
    ) {
        session?.disconnect()
        controller = interfaceController
        let root = CPListTemplate(title: "Laya", sections: [])
        list = root
        interfaceController.setRootTemplate(root, animated: false, completion: nil)
        session = IosCarPlaySession(engine: iOSApp.audioEngine, cast: iOSApp.castNative, host: self)
    }

    func templateApplicationScene(
        _ templateApplicationScene: CPTemplateApplicationScene,
        didDisconnectInterfaceController interfaceController: CPInterfaceController
    ) {
        guard interfaceController === controller else { return }
        session?.disconnect()
        session = nil
        list = nil
        controller = nil
    }

    func publish(queueTitle: String, downloadsTitle: String, emptyTitle: String,
                 queue: [CarPlayTrack], downloads: [CarPlayTrack]) {
        guard let list else { return }
        list.emptyViewTitleVariants = [emptyTitle]
        // The vehicle may further restrict the number of items, across both sections.
        let limit = CPListTemplate.maximumItemCount
        let reserved = CPListTemplate.maximumSectionCount > 1 ? min(downloads.count, limit / 2) : 0
        let upcoming = queue.prefix(limit - reserved).map(row)
        let saved = downloads.prefix(limit - upcoming.count).map(row)
        var sections: [CPListSection] = []
        if !upcoming.isEmpty {
            sections.append(CPListSection(items: upcoming, header: queueTitle, sectionIndexTitle: nil))
        }
        if !saved.isEmpty && sections.count < CPListTemplate.maximumSectionCount {
            sections.append(CPListSection(items: saved, header: downloadsTitle, sectionIndexTitle: nil))
        }
        list.updateSections(sections)
    }

    private func row(_ track: CarPlayTrack) -> CPListItem {
        let item = CPListItem(text: track.title, detailText: track.artist)
        item.isPlaying = track.playing
        item.handler = { [weak self] _, finish in
            defer { finish() }
            guard let self, let controller = self.controller, self.session?.select(track: track) == true,
                  controller.topTemplate !== CPNowPlayingTemplate.shared else { return }
            controller.pushTemplate(CPNowPlayingTemplate.shared, animated: true, completion: nil)
        }
        return item
    }
}
