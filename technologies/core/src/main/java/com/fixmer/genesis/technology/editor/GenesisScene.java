package com.fixmer.genesis.technology.editor;

import com.fixmer.genesis.technology.creation.CreationCatalog145.Direction;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A projected orbital scene. Coordinates, materials and hit testing are independent of Minecraft. */
public final class GenesisScene {
    private static final double TAU = 2 * Math.PI;
    private static final int ORBIT_SEGMENTS = 84;
    private static final double CAMERA_DISTANCE = 1450;
    private static final double[] RADII = {220, 288, 358};
    private static final List<Orbiter> ORBITERS = List.of(
            new Orbiter(Direction.MODS, 1, 5.51, 41, module()),
            new Orbiter(Direction.DATAPACKS, 1, 2.55, 36, cartridges()),
            new Orbiter(Direction.MAPS, 0, 4.59, 41, terrain()),
            new Orbiter(Direction.SERVERS, 2, .79, 39, rack()),
            new Orbiter(Direction.SHADERS, 2, 3.78, 46, optic()),
            new Orbiter(Direction.MODPACKS, 1, 1.70, 36, crate()),
            new Orbiter(Direction.RESOURCEPACKS, 2, .04, 39, swatches()));
    private static final Mesh CORE = crystal(4, 1.31, .90);
    private static final double OUTER_RADIUS = ORBITERS.stream()
            .mapToDouble(item->RADII[item.orbit()]+item.size()*item.mesh().radius()).max().orElseThrow();
    private static final double ORBITER_HEIGHT = ORBITERS.stream().mapToDouble(item->item.size()*item.mesh().height()).max().orElseThrow();
    private GenesisScene() {}

    public record Camera(double yaw, double pitch, double zoom) {
        public static Camera home() { return new Camera(-.08,.62,1); }
        public Camera drag(double dx,double dy) {
            if(!Double.isFinite(dx)||!Double.isFinite(dy))return this;
            return new Camera((yaw+dx*.011)%TAU,Math.clamp(pitch+dy*.009,.26,1.26),zoom);
        }
        public Camera zoomBy(double amount) {
            return Double.isFinite(amount)?new Camera(yaw,pitch,Math.clamp(zoom+amount*.07,.78,1.45)):this;
        }
    }

    public enum Material { BODY, TRIM, LIGHT }

    public record Point(float x, float y, float depth) {
        public float perspective() { return (float) GenesisScene.perspective(depth); }
    }
    public record Surface(List<Point> corners, float light, float depth, Material material) {
        public Surface(List<Point> corners,float light,float depth) { this(corners,light,depth,Material.BODY); }
        /** Reciprocal camera distance is affine across the projected face. */
        public double depthAt(double x, double y) {
            Point a = corners.getFirst();
            for (int i = 1; i + 1 < corners.size(); i++) {
                Point b = corners.get(i), c = corners.get(i + 1);
                double denominator = cross(b.x() - a.x(), b.y() - a.y(), c.x() - a.x(), c.y() - a.y());
                if (Math.abs(denominator) < 1e-8) continue;
                double wb = cross(x - a.x(), y - a.y(), c.x() - a.x(), c.y() - a.y()) / denominator;
                double wc = cross(b.x() - a.x(), b.y() - a.y(), x - a.x(), y - a.y()) / denominator;
                double wa = 1 - wb - wc;
                if (Math.min(wa, Math.min(wb, wc)) >= -1e-6)
                    return CAMERA_DISTANCE / (wa * a.perspective() + wb * b.perspective() + wc * c.perspective())
                            - CAMERA_DISTANCE;
            }
            return Double.POSITIVE_INFINITY;
        }
    }
    public record Body(Direction direction, Point center, float radius, int orbit, List<Surface> faces) {}
    public record Frame(List<List<Point>> orbits, List<Point> coreRing, List<Body> bodies) {
        public Body pick(double x, double y) {
            double nearest = Double.POSITIVE_INFINITY;
            Body selected = null;
            for (Body body : bodies) for (Surface face : body.faces()) {
                double depth = face.depthAt(x, y);
                if (depth < nearest) {
                    nearest = depth;
                    selected = body;
                }
            }
            if (selected != null) return selected.direction() == null ? null : selected;
            // A small margin helps with the narrow tips when no solid surface covers the pointer.
            double closest = Double.POSITIVE_INFINITY;
            for (Body body : bodies) {
                float reach = Math.max(12, body.radius() + 5);
                double dx = x - body.center().x(), dy = y - body.center().y();
                double distance = dx * dx + dy * dy;
                if (body.direction() != null && distance <= reach * reach && distance <= closest) {
                    selected = body;
                    closest = distance;
                }
            }
            return selected;
        }
    }

    private static double cross(double ax, double ay, double bx, double by) { return ax * by - ay * bx; }

    private static double perspective(double depth) { return 1 / (1 + depth / CAMERA_DISTANCE); }

    public static Frame frame(int width, int height, double yaw, double pitch, double zoom, double seconds) {
        View view = new View(width, height, yaw, pitch, zoom);
        var tracks = new ArrayList<List<Point>>(RADII.length);
        for (double radius : RADII) tracks.add(orbit(view, radius));
        var objects = new ArrayList<Body>(1 + ORBITERS.size());
        objects.add(body(view, null, 0, 0, 74, -1, CORE, .59 + seconds * .14));
        for (Orbiter item : ORBITERS) {
            double angle = item.phase() + seconds * (.033 - item.orbit() * .005);
            double r = RADII[item.orbit()];
            objects.add(body(view, item.direction(), Math.cos(angle) * r, Math.sin(angle) * r,
                    item.size(), item.orbit(), item.mesh(), .42 + item.phase() + seconds * .21));
        }
        objects.sort(Comparator.comparingDouble(node -> -node.center().depth()));
        return new Frame(List.copyOf(tracks), orbit(view, 111), List.copyOf(objects));
    }

    private static List<Point> orbit(View view, double radius) {
        var points = new ArrayList<Point>(ORBIT_SEGMENTS);
        for (int i = 0; i < ORBIT_SEGMENTS; i++) {
            double angle = TAU * i / ORBIT_SEGMENTS;
            points.add(view.project(Math.cos(angle) * radius, 0, Math.sin(angle) * radius));
        }
        return List.copyOf(points);
    }

    private static Body body(View view, Direction id, double x, double z, float size,
                             int orbit, Mesh mesh, double spin) {
        Point center = view.project(x, 0, z);
        var points = new Point[mesh.vertices().size()];
        double c = Math.cos(spin), s = Math.sin(spin);
        for (int i = 0; i < points.length; i++) {
            Vertex v = mesh.vertices().get(i);
            points[i] = view.project(x + size * (v.x() * c - v.z() * s), size * v.y(),
                    z + size * (v.x() * s + v.z() * c));
        }
        var faces = new ArrayList<Surface>();
        for (var face : mesh.faces()) {
            int[] indices=face.indices;
            var corners = new ArrayList<Point>(indices.length);
            float depth = 0;
            for (int index : indices) {
                corners.add(points[index]);
                depth += points[index].depth();
            }
            Point a = corners.get(0), b = corners.get(1), d = corners.get(2);
            float ux = b.x() - a.x(), uy = b.y() - a.y(), uz = (b.depth() - a.depth()) * view.scale;
            float vx = d.x() - a.x(), vy = d.y() - a.y(), vz = (d.depth() - a.depth()) * view.scale;
            // The meshes wind inward. Reverse the normal before testing the projected face.
            float nx = uz * vy - uy * vz, ny = ux * vz - uz * vx, nz = uy * vx - ux * vy;
            if (nz <= 1e-5f) continue;
            double length = Math.sqrt(nx * nx + ny * ny + nz * nz);
            float light = (float) Math.clamp((-.44 * nx - .55 * ny + .71 * nz) / length, .08, 1.0);
            faces.add(new Surface(List.copyOf(corners), light, depth / indices.length,face.material));
        }
        faces.sort(Comparator.comparingDouble(surface -> -surface.depth()));
        return new Body(id, center, (float)(size * Math.max(mesh.radius(),mesh.height()) * view.scale * center.perspective()),
                orbit, List.copyOf(faces));
    }

    private record Orbiter(Direction direction, int orbit, double phase, float size, Mesh mesh) {}
    private record Vertex(double x, double y, double z) {}
    private record Face(int[] indices,Material material) {}
    private record Mesh(List<Vertex> vertices, List<Face> faces,double radius,double height) {
        Mesh(List<Vertex> vertices,List<Face> faces){
            this(List.copyOf(vertices),List.copyOf(faces),vertices.stream().mapToDouble(v->Math.hypot(v.x,v.z)).max().orElse(1),
                    vertices.stream().mapToDouble(v->Math.abs(v.y)).max().orElse(1));
        }
    }

    private static Mesh crystal(int sides, double height, double width) {
        var vertices = new ArrayList<Vertex>();
        vertices.add(new Vertex(0, height, 0));
        vertices.add(new Vertex(0, -height, 0));
        addRing(vertices, sides, 0, width, .23);
        var faces = new ArrayList<Face>();
        for (int i = 0; i < sides; i++) {
            int a = i + 2, b = (i + 1) % sides + 2;
            faces.add(new Face(new int[]{0, a, b},Material.BODY));
            faces.add(new Face(new int[]{1, b, a},Material.BODY));
        }
        return new Mesh(vertices, faces);
    }

    private static Mesh module() {
        var mesh=new Builder().box(0,-.20,0,.73,.60,.73,Material.BODY)
                .box(0,-.66,0,.76,.12,.76,Material.TRIM);
        for(double x:new double[]{-.34,.34})for(double z:new double[]{-.34,.34})
            mesh.box(x,.53,z,.18,.13,.18,Material.LIGHT);
        return mesh.build();
    }

    private static Mesh cartridges() {
        var mesh=new Builder();
        for(int i=-1;i<=1;i++){
            double y=i*.45,x=i*.13;
            mesh.box(x,y,0,.85,.17,.65,i==0?Material.TRIM:Material.BODY)
                    .box(x-.42,y,.68,.19,.08,.035,Material.LIGHT);
        }
        return mesh.build();
    }

    private static Mesh terrain() {
        return new Builder().box(0,-.53,0,.89,.17,.75,Material.TRIM)
                .box(0,-.31,0,.83,.10,.69,Material.BODY)
                .box(-.37,-.03,.16,.38,.25,.47,Material.BODY)
                .box(.29,.08,-.23,.40,.32,.34,Material.LIGHT)
                .box(.27,.58,-.21,.055,.21,.055,Material.TRIM)
                .box(.40,.72,-.21,.17,.085,.043,Material.LIGHT).build();
    }

    private static Mesh rack() {
        var mesh=new Builder().box(0,0,0,.54,.91,.46,Material.TRIM);
        for(int i=-1;i<=1;i++){
            double y=i*.54;
            mesh.box(0,y,0,.59,.22,.54,Material.BODY);
            for(double side:new double[]{-1,1})mesh.box(.33,y,side*.56,.067,.061,.023,Material.LIGHT);
        }
        return mesh.build();
    }

    private static Mesh optic() {
        return new Builder().box(0,-.68,0,.85,.14,.50,Material.TRIM)
                .prism(0,.02,0,3,.60,.65,Material.BODY)
                .prism(0,.65,0,3,.035,.65,Material.LIGHT).build();
    }

    private static Mesh crate() {
        var mesh=new Builder().box(0,-.17,0,.75,.46,.66,Material.BODY)
                .box(0,.40,0,.80,.11,.71,Material.TRIM);
        for(double x:new double[]{-.45,.45})
            mesh.box(x,.53,0,.115,.032,.70,Material.LIGHT);
        return mesh.box(0,.17,-.69,.14,.17,.052,Material.LIGHT).build();
    }

    private static Mesh swatches() {
        return new Builder().box(0,-.25,0,.83,.37,.58,Material.TRIM)
                .box(-.54,.19,0,.25,.11,.55,Material.LIGHT)
                .box(0,.31,0,.25,.23,.55,Material.BODY)
                .box(.54,.23,0,.25,.15,.55,Material.TRIM).build();
    }

    private static final class Builder {
        private final List<Vertex> vertices=new ArrayList<>();
        private final List<Face> faces=new ArrayList<>();

        Builder box(double x,double y,double z,double w,double h,double d,Material color){
            int start=vertices.size();
            for(double yy:new double[]{y+h,y-h}){
                vertices.add(new Vertex(x+w,yy,z-d));vertices.add(new Vertex(x+w,yy,z+d));
                vertices.add(new Vertex(x-w,yy,z+d));vertices.add(new Vertex(x-w,yy,z-d));
            }
            sides(start,4,color);
            return this;
        }

        Builder prism(double x,double y,double z,int count,double height,double radius,Material color){
            int start=vertices.size();
            for(double level:new double[]{y+height,y-height})for(int i=0;i<count;i++){
                double angle=TAU*i/count+.25;
                vertices.add(new Vertex(x+radius*Math.cos(angle),level,z+radius*Math.sin(angle)));
            }
            sides(start,count,color);
            return this;
        }

        private void sides(int start,int count,Material color){
            int[] top=new int[count],bottom=new int[count];
            for(int i=0;i<count;i++){
                int next=start+(i+1)%count, corner=start+i;
                top[i]=corner;bottom[i]=start+2*count-1-i;
                faces.add(new Face(new int[]{corner,corner+count,next+count,next},color));
            }
            faces.add(new Face(top,color));faces.add(new Face(bottom,color));
        }

        Mesh build(){return new Mesh(vertices,faces);}
    }

    private static void addRing(List<Vertex> v, int sides, double y, double radius, double offset) {
        for (int i = 0; i < sides; i++) {
            double angle = TAU * i / sides + offset;
            v.add(new Vertex(radius * Math.cos(angle), y, radius * Math.sin(angle)));
        }
    }

    private static final class View {
        private final float scale;
        private final double halfWidth, halfHeight, cy, sy, cp, sp;
        View(int width, int height, double yaw, double pitch, double zoom) {
            halfWidth = width * .5;
            halfHeight = height * .5;
            cy = Math.cos(yaw);
            sy = Math.sin(yaw);
            cp = Math.cos(pitch);
            sp = Math.sin(pitch);
            double outerRadius = OUTER_RADIUS;
            double objectHeight = ORBITER_HEIGHT;
            double depthByRadius = outerRadius * Math.abs(cp) / CAMERA_DISTANCE;
            double heightFactor = 1 - objectHeight * Math.abs(sp) / CAMERA_DISTANCE;
            double fitWidth = 2 * outerRadius / Math.sqrt(heightFactor * heightFactor - depthByRadius * depthByRadius);
            double fitHeight = 2 * Math.max(175, (outerRadius * Math.abs(sp) + objectHeight * Math.abs(cp))
                    / (heightFactor - depthByRadius));
            scale = (float) (Math.max(0, Math.min((width - 20) / fitWidth, (height - 20) / fitHeight)) * zoom);
        }
        Point project(double x, double y, double z) {
            double across = x * cy - z * sy;
            double rotated = x * sy + z * cy;
            double high = y * cp + rotated * sp;
            double depth = rotated * cp - y * sp;
            double pixel = scale * perspective(depth);
            return new Point((float) (halfWidth + across * pixel), (float) (halfHeight - high * pixel), (float) depth);
        }
    }
}
