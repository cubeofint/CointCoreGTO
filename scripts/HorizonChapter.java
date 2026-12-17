import Crazer.cubeofinterest.cointcoregto.HubGuide;
import java.nio.file.Files;
import java.nio.file.Path;

/** Standalone chapter generator. Compile together with HubGuide.java using UTF-8. */
class HorizonChapter {
    private static String quote(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n","\\n") + "\"";
    }

    public static void main(String[] args) throws Exception {
        var tiers = new String[]{"LuV","ZPM","UV","UHV","UEV","UIV","UXV","OpV","MAX"};
        // All branches can be started independently, including visits made before joining a team.
        var x = new int[]{-4,-2,0,-1,1,-2,0,2,3,5,-3};
        var y = new int[]{0,0,0,-2,-2,2,2,2,0,0,-2};
        var text = new StringBuilder("""
                {
                    filename: "coint_horizon"
                    group: ""
                    icon: "cointcoregto:project/reactor_nucleus"
                    id: "%016X"
                    order_index: 1
                    title: "Мировые проекты · Горизонт"
                    subtitle: ["Обучение инженеров GregTech. Личный прогресс — /stationguide"]
                    default_quest_shape: "hexagon"
                    quests: [
                """.formatted(HubGuide.CHAPTER));
        for (var page : HubGuide.ALL) {
            text.append("""
                      {
                        id: "%016X"
                        x: %dd
                        y: %dd
                        icon: "%s"
                        title: %s
                        subtitle: "Горизонт · %02d / %d"
                        description: [%s, "", %s, "", "§7Зачёт команды в полном сезоне. Личный маршрут — /stationguide"]
                        tasks: [
                    """.formatted(page.questId(),x[page.slot],y[page.slot],page.icon,quote(page.title),
                    page.ordinal()+1,HubGuide.ALL.size(),quote(page.description),quote(page.objective)));
            for (int i=0;i<page.tasks();i++) {
                var name=page==HubGuide.BUILD ? "Смета · "+tiers[i] : page.label;
                text.append("          { id: \"%016X\", type: \"custom\", title: %s, icon: \"%s\" }\n"
                        .formatted(page.taskId(i),quote(name),page.icon));
            }
            text.append("        ]\n      }\n");
        }
        var folder = Files.createDirectories(Path.of(args[0]));
        Files.writeString(folder.resolve("coint_horizon.snbt"),text.append("    ]\n}\n"));
    }
}
