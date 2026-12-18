package Crazer.cubeofinterest.cointcoregto.industry;

import java.util.List;

/** A null form means the original GT layout or a disabled custom controller. */
record StructureVersion(long revision, long time, String author, String operation, StructureForm form) {
    static final int LIMIT=30;

    static StructureVersion original(StructureForm form) {
        return new StructureVersion(0,0,"",form==null ? "Исходное состояние" : "До журнала",form);
    }

    // The operator requests the geometry only when opening a particular row.
    record Row(long revision,long time,String author,String operation,String name,String size) {}
    record Index(String id,List<Row> rows) {}
    record Detail(String id,int index,StructureVersion value) {}

    static Index index(StructureLibrary book,String id) {
        return new Index(id,book.timeline(id).stream().map(v->{
            var f=v.form();
            String name=f!=null ? f.name() : id.startsWith("project_custom_") ? "Отключено" : "Заводская";
            String size=f!=null ? f.width()+" × "+f.height()+" × "+f.depth() : "";
            return new Row(v.revision(),v.time(),v.author(),v.operation(),name,size);
        }).toList());
    }
}
