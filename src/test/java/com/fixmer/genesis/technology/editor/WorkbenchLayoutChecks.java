package com.fixmer.genesis.technology.editor;

import com.fixmer.genesis.technology.editor.EditorLayout.Rect;
import java.util.List;
import com.fixmer.genesis.technology.creation.CreationCatalog145.Direction;

public final class WorkbenchLayoutChecks {
    public static void main(String[] args) {
        int cases=0;
        for(int w:new int[]{0,1,24,45,128,174,215,384,640,1920,3840}){
            for(int h:new int[]{0,1,18,25,44,86,150,216,360,1080}){
                var bar=new Rect(40,11,w,Math.min(h,WorkbenchLayout.HEADER_HEIGHT));
                for(boolean project:new boolean[]{false,true})for(boolean run:new boolean[]{false,true}){
                    var l=WorkbenchLayout.header(bar,project,run);
                    assertLayout(bar,List.of(l.collection(),l.search(),l.palette(),l.menu(),
                            l.section(),l.project(),l.run(),l.runOptions()));
                    if(w>=174&&h>=44&&(l.search().width()<40||l.collection().width()<48)){
                        throw new AssertionError("Navigation unreachable at "+w);
                    }
                    cases++;
                }
                var status=WorkbenchLayout.progress(w,h);
                assertLayout(new Rect(0,0,w,h),List.of(status.card()));
                assertLayout(status.card(),List.of(status.title(),status.message(),status.activity(),status.footer()));
                for(double t:new double[]{-1,0,.5,1,1.5,2,Double.NaN,Double.POSITIVE_INFINITY}){
                    assertLayout(status.activity(),List.of(WorkbenchLayout.activity(status.activity(),t,false)));
                    assertLayout(status.activity(),List.of(WorkbenchLayout.activity(status.activity(),t,true)));
                }
                var chrome=WorkbenchLayout.chrome(bar,true);
                assertLayout(bar,List.of(chrome.back(),chrome.forward(),chrome.search(),chrome.more(),
                        chrome.project(),chrome.run(),chrome.runOptions()));
                var outer=new Rect(0,0,w,h);
                var sidebar=WorkbenchLayout.sidebar(outer);
                assertLayout(outer,List.of(sidebar.genesis(),sidebar.direction(),sidebar.rows(),sidebar.workspace()));
                var rows=WorkbenchLayout.rows(sidebar.rows(),10,100);
                for(int j=rows.first();j<rows.first()+rows.count();j++)assertLayout(sidebar.rows(),List.of(rows.at(j)));
                if(rows.count()>0&&rows.reveal(0)!=0)throw new AssertionError("First row cannot be reached");
                for(boolean show:new boolean[]{false,true}){
                    var home=WorkbenchLayout.overview(w,h,show);
                    assertLayout(outer,List.of(home.heading(),home.navigation(),home.scene(),home.guide(),home.tips(),home.editor()));
                    if(w>=384&&h>=216&&show&&home.guide().height()<45)throw new AssertionError("Guide too short");
                }
                assertLayout(outer,WorkbenchLayout.searchModes(outer,6));
                var browser=FileBrowserLayout.layout(w,h);
                assertLayout(outer,List.of(browser.window()));
                assertLayout(browser.window(),List.of(browser.title(),browser.toolbar(),browser.filters(),
                        browser.places(),browser.columns(),browser.files(),browser.status(),browser.actions()));
                for(int index:new int[]{-1,0,2,5}){
                    var tabs=DocumentTabs.layout(bar,new int[]{60,76,174,68,116,144},1,index);
                    var regions=new java.util.ArrayList<>(tabs.tabs().stream().map(DocumentTabs.Tab::bounds).toList());
                    regions.add(tabs.previous());regions.add(tabs.next());
                    assertLayout(bar,regions);
                    if(w>0&&index>=0&&tabs.tabs().stream().noneMatch(t->t.index()==index))
                        throw new AssertionError("Revealed document is outside the strip");
                }
                assertLayout(browser.files(),List.of(WorkbenchLayout.hint(browser.files(),320,100,w,h)));
                cases+=5;
                cases++;
            }
        }
        var history=new NavigationHistory<String>(3);
        for(String item:List.of("mods","data","servers","maps"))history.visit(item);
        if(!history.back().equals("servers")||!history.back().equals("data")||history.canBack())
            throw new AssertionError("Bounded history");
        if(!history.forward().equals("servers"))throw new AssertionError("History forward");
        history.visit("shaders");
        if(history.canForward())throw new AssertionError("Stale forward branch");

        for(int bg:new int[]{0xff0d0b16,0xfff1eef4}){
            var theme=new WorkbenchTheme(bg,bg,bg,bg,bg,bg,bg,bg);
            for(var role:WorkbenchTheme.Role.values()){
                var control=theme.control(role,true,true,true);
                if(WorkbenchTheme.contrast(control.text(),control.fill())<4.5
                        ||WorkbenchTheme.contrast(control.focus(),control.fill())<3)
                    throw new AssertionError("Unreadable focused control");
            }
        }
        int sceneCases=0;
        for(int w:new int[]{150,260,560,920})for(int h:new int[]{92,150,310,520})
            for(double tilt:new double[]{.26,.62,1.26})for(double rotation:new double[]{-1.3,-.08,.6,2.8}){
                var frame=GenesisScene.frame(w,h,rotation,tilt,1,4);
                if(frame.bodies().size()!=Direction.values().length+1||frame.orbits().size()!=3)
                    throw new AssertionError("Scene categories or orbits");
                for(var body:frame.bodies()){
                    if(body.faces().isEmpty()||!Float.isFinite(body.center().depth()))
                        throw new AssertionError("Invalid or invisible shape");
                    if(!outerBound(body.center().x(),w)||!outerBound(body.center().y(),h))
                        throw new AssertionError("Overview object outside its viewport");
                    for(var face:body.faces())for(var vertex:face.corners())
                        if(!outerBound(vertex.x(),w)||!outerBound(vertex.y(),h))
                            throw new AssertionError("Overview mesh outside its viewport");
                }
                var orbit=frame.orbits().getLast();
                var top=orbit.stream().min(java.util.Comparator.comparingDouble(GenesisScene.Point::y)).orElseThrow();
                var bottom=orbit.stream().max(java.util.Comparator.comparingDouble(GenesisScene.Point::y)).orElseThrow();
                if(!(top.depth()>0 && bottom.depth()<0))throw new AssertionError("Camera below the orbital plane");
                sceneCases++;
            }
        assertOcclusion();
        assertDrag();
        assertBranches();
        System.out.println("Genesis projection cases passed: "+sceneCases);
        System.out.println("Workbench header and progress layout cases passed: "+cases);
    }

    private static boolean outerBound(float coordinate,int size){return coordinate>=0&&coordinate<=size;}

    private static void assertDrag(){
        var camera=GenesisScene.Camera.home();
        var origin=nearOrbitPoint(camera);
        if(nearOrbitPoint(camera.drag(12,0)).x()<=origin.x()||nearOrbitPoint(camera.drag(-12,0)).x()>=origin.x()
                ||nearOrbitPoint(camera.drag(0,12)).y()<=origin.y()||nearOrbitPoint(camera.drag(0,-12)).y()>=origin.y())
            throw new AssertionError("The near side of the orbit must follow the drag");
        if(camera.drag(0,999).pitch()>1.26||camera.zoomBy(999).zoom()>1.45)
            throw new AssertionError("Camera went out of bounds");
    }

    private static GenesisScene.Point nearOrbitPoint(GenesisScene.Camera c){
        return GenesisScene.frame(620,360,c.yaw(),c.pitch(),c.zoom(),0).orbits().getLast().get(63);
    }

    private static void assertBranches(){
        var rows=FileTreeBranches.layout(new int[]{0,1,2,1,2,3,3,2,0,1});
        if(!rows.get(2).lastSibling()||!rows.get(2).continuingColumns().equals(List.of(0))
                ||rows.get(5).lastSibling()||!rows.get(5).continuingColumns().equals(List.of(1))
                ||!rows.get(6).lastSibling()||rows.get(7).expanded()||!rows.get(8).expanded()
                ||!rows.get(9).continuingColumns().isEmpty())
            throw new AssertionError("Tree connectors continue through closed or unrelated branches");
    }

    private static void assertOcclusion() {
        var core = testBody(null, 0, 500);
        var foreground = testBody(Direction.MODS, -50, 600);
        var background = testBody(Direction.MAPS, 50, -600);
        var frame = new GenesisScene.Frame(List.of(),List.of(),List.of(foreground,core,background));
        if(frame.pick(3,3)!=foreground)throw new AssertionError("Projected face must win over the center depth and list order");
        frame = new GenesisScene.Frame(List.of(),List.of(),List.of(core,background));
        if(frame.pick(3,3)!=null)throw new AssertionError("An opaque core must block the shape behind it");
        if(frame.pick(700,700)!=null)throw new AssertionError("Empty background must not select a shape");
    }

    private static GenesisScene.Body testBody(Direction direction, float surface, float center) {
        var points=List.of(new GenesisScene.Point(0,0,surface),new GenesisScene.Point(10,0,surface),
                new GenesisScene.Point(0,10,surface));
        return new GenesisScene.Body(direction,new GenesisScene.Point(4,4,center),12,0,
                List.of(new GenesisScene.Surface(points,.8f,surface)));
    }

    private static void assertLayout(Rect outer,List<Rect> regions) {
        for(int i=0;i<regions.size();i++){
            var a=regions.get(i);
            if(a.x()<outer.x()||a.y()<outer.y()||a.right()>outer.right()||a.bottom()>outer.bottom())
                throw new AssertionError(a+" outside "+outer);
            for(int j=i+1;j<regions.size();j++){
                var b=regions.get(j);
                if(a.x()<b.right()&&b.x()<a.right()&&a.y()<b.bottom()&&b.y()<a.bottom()
                        &&a.width()>0&&a.height()>0&&b.width()>0&&b.height()>0)
                    throw new AssertionError(a+" overlaps "+b);
            }
        }
    }
}
