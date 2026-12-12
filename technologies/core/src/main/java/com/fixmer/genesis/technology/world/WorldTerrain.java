package com.fixmer.genesis.technology.world;

import java.util.ArrayList;
import java.util.List;

import static com.fixmer.genesis.technology.world.WorldSurvey.SIDE;
import static com.fixmer.genesis.technology.world.WorldSurvey.TOTAL;

/** Projects the surveyed surface and resolves clicks against the same faces that are drawn. */
public final class WorldTerrain {
    private WorldTerrain() {}

    public record Camera(double yaw, double pitch, double zoom, double offsetX, double offsetY) {
        public static Camera home() { return new Camera(Math.PI / 4, .72, 1, 0, 0); }
        public Camera rotate(double x, double y) {
            double nextYaw = Math.IEEEremainder(yaw + x * .014, Math.TAU);
            return new Camera(nextYaw, Math.clamp(pitch + y * .012, .20, Math.PI / 2), zoom, offsetX, offsetY);
        }
        public Camera zoom(double steps) {
            return new Camera(yaw, pitch, Math.clamp(zoom * Math.pow(1.13, steps), .65, 3.2), offsetX, offsetY);
        }
        public Camera pan(double x, double y) {
            return new Camera(yaw, pitch, zoom, Math.clamp(offsetX + x, -.85, .85),
                    Math.clamp(offsetY + y, -.85, .85));
        }
        public Camera topDown() { return new Camera(0, Math.PI / 2, zoom, offsetX, offsetY); }
    }

    public record Point(float x, float y, float depth) {}

    public record Face(int cell, float light, Point a, Point b, Point c, Point d) {
        private double depthAt(double x, double y) {
            double hit = triangle(a, b, c, x, y);
            return hit == Double.NEGATIVE_INFINITY ? triangle(a, c, d, x, y) : hit;
        }
    }

    public record Frame(List<Face> faces) {
        public Frame { faces = List.copyOf(faces); }

        public int pick(double x, double y) {
            double nearest = Double.NEGATIVE_INFINITY;
            int hit = -1;
            for (Face face : faces) {
                double depth = face.depthAt(x, y);
                if (depth >= nearest && depth != Double.NEGATIVE_INFINITY) {
                    nearest = depth;
                    hit = face.cell();
                }
            }
            return hit;
        }
    }

    public static Frame project(WorldSurvey.Snapshot snapshot, int width, int height, Camera camera) {
        var summary = snapshot.summary();
        if (summary.surfaces() == 0) return new Frame(List.of());
        var projection = new Projection(width, height, camera, summary.minY(), summary.maxY());
        List<Face> faces = new ArrayList<>();
        for (int index = 0; index < TOTAL; index++) {
            var surface = snapshot.at(index);
            if (surface == null) continue;
            int col = index % SIDE;
            int row = index / SIDE;
            int y = surface.y();
            Point northwest = projection.point(col, y, row);
            Point northeast = projection.point(col + 1, y, row);
            Point southeast = projection.point(col + 1, y, row + 1);
            Point southwest = projection.point(col, y, row + 1);
            faces.add(new Face(index, 1f, northwest, northeast, southeast, southwest));
            wall(faces, snapshot, projection, index, col - 1, row, y, northwest, southwest, .69f, col, row, col, row + 1);
            wall(faces, snapshot, projection, index, col + 1, row, y, northeast, southeast, .86f, col + 1, row, col + 1, row + 1);
            wall(faces, snapshot, projection, index, col, row - 1, y, northwest, northeast, .63f, col, row, col + 1, row);
            wall(faces, snapshot, projection, index, col, row + 1, y, southwest, southeast, .79f, col, row + 1, col + 1, row + 1);
        }
        return new Frame(faces);
    }

    private static void wall(List<Face> faces, WorldSurvey.Snapshot snapshot, Projection projection, int index,
                             int neighborX, int neighborZ, int height, Point a, Point b, float light,
                             int ax, int az, int bx, int bz) {
        var neighbor = neighborX >= 0 && neighborX < SIDE && neighborZ >= 0 && neighborZ < SIDE
                ? snapshot.at(neighborZ * SIDE + neighborX) : null;
        int bottom = neighbor == null ? snapshot.summary().minY() - 3 : neighbor.y();
        if (bottom < height)
            faces.add(new Face(index, light, a, b, projection.point(bx, bottom, bz), projection.point(ax, bottom, az)));
    }

    private static final class Projection {
        private final double centerX, centerY, scale, vertical, middleY;
        private final double cosYaw, sinYaw, cosPitch, sinPitch;

        private Projection(int width, int height, Camera camera, int minY, int maxY) {
            centerX = width * (.5 + camera.offsetX());
            centerY = height * (.5 + camera.offsetY());
            middleY = (minY + maxY) * .5;
            vertical = Math.min(.60, 16.0 / (maxY - minY + 1));
            cosYaw = Math.cos(camera.yaw());
            sinYaw = Math.sin(camera.yaw());
            cosPitch = Math.cos(camera.pitch());
            sinPitch = Math.sin(camera.pitch());
            double span = SIDE * (Math.abs(cosYaw) + Math.abs(sinYaw));
            double heightSpan = span * sinPitch + (maxY - minY + 6) * vertical * cosPitch;
            scale = Math.max(0, Math.min((width - 16) / span, (height - 16) / heightSpan)) * camera.zoom();
        }

        private Point point(int column, int height, int row) {
            double x = column - SIDE * .5;
            double z = row - SIDE * .5;
            double y = (height - middleY) * vertical;
            double horizontal = x * cosYaw - z * sinYaw;
            double forward = x * sinYaw + z * cosYaw;
            return new Point((float) (centerX + horizontal * scale),
                    (float) (centerY + (forward * sinPitch - y * cosPitch) * scale),
                    (float) (50 + forward * cosPitch + y * sinPitch));
        }
    }

    private static double triangle(Point a, Point b, Point c, double x, double y) {
        double divisor = (b.y() - c.y()) * (a.x() - c.x()) + (c.x() - b.x()) * (a.y() - c.y());
        if (Math.abs(divisor) < 1E-5) return Double.NEGATIVE_INFINITY;
        double u = ((b.y() - c.y()) * (x - c.x()) + (c.x() - b.x()) * (y - c.y())) / divisor;
        double v = ((c.y() - a.y()) * (x - c.x()) + (a.x() - c.x()) * (y - c.y())) / divisor;
        double w = 1 - u - v;
        return u >= 0 && v >= 0 && w >= 0 ? u * a.depth() + v * b.depth() + w * c.depth()
                : Double.NEGATIVE_INFINITY;
    }
}
