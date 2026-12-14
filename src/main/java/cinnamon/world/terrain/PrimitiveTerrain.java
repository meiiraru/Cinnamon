package cinnamon.world.terrain;

import cinnamon.math.MatrixStack;
import cinnamon.model.GeometryHelper;
import cinnamon.model.Vertex;
import cinnamon.model.VertexHelper;
import cinnamon.model.material.MaterialTexture;
import cinnamon.registry.TerrainRegistry;
import cinnamon.render.Camera;
import cinnamon.render.batch.VertexConsumer;
import cinnamon.utils.Colors;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

public class PrimitiveTerrain extends Terrain {
    private final Vertex[][] vertices;

    public PrimitiveTerrain(Vertex[][] vertices) {
        this(vertices, true);
    }

    public PrimitiveTerrain(Vertex[][] vertices, boolean smooth) {
        super(null, TerrainRegistry.CUSTOM);
        this.vertices = smooth ? recalculateNormals(vertices) : vertices;
        this.preciseCollider.add(aabb);
    }

    @Override
    public void render(Camera camera, MatrixStack matrices, float delta) {
        //matrices.pushMatrix();
        //transform.applyTransform(matrices);
        //Vertex[][] newVerts = new Vertex[vertices.length][];
        //for (int i = 0; i < vertices.length; i++) {
        //    newVerts[i] = new Vertex[vertices[i].length];
        //    for (int j = 0; j < vertices[i].length; j++) {
        //        newVerts[i][j] = vertices[i][j].duplicate().mul(matrices);
        //    }
        //}
        //matrices.popMatrix();
        if (this.getMaterial() == null)
            VertexConsumer.WORLD_MAIN.consume(vertices);
        else {
            MaterialTexture albedo = this.getMaterial().getAlbedo();
            VertexConsumer.WORLD_MAIN.consume(vertices, albedo.texture(), albedo.params());
        }
    }

    @Override
    public void calculateBounds() {
        if (vertices == null || vertices.length == 0 || vertices[0].length == 0) {
            super.calculateBounds();
            return;
        }

        float minX = Integer.MAX_VALUE; float maxX = Integer.MIN_VALUE;
        float minY = Integer.MAX_VALUE; float maxY = Integer.MIN_VALUE;
        float minZ = Integer.MAX_VALUE; float maxZ = Integer.MIN_VALUE;

        for (Vertex[] vertexArr : vertices) {
            for (Vertex vertex : vertexArr) {
                Vector3f pos = vertex.getPos();
                if (pos.x < minX) minX = pos.x;
                if (pos.x > maxX) maxX = pos.x;
                if (pos.y < minY) minY = pos.y;
                if (pos.y > maxY) maxY = pos.y;
                if (pos.z < minZ) minZ = pos.z;
                if (pos.z > maxZ) maxZ = pos.z;
            }
        }

        this.aabb.set(minX, minY, minZ, maxX, maxY, maxZ);
        updateTerrainInWorld();
    }

    public Vertex[][] getVertices() {
        return vertices;
    }

    public void setColor(int argb) {
        for (Vertex[] face : vertices)
            for (Vertex vertex : face)
                vertex.color(argb);
    }

    private static Vertex[][] recalculateNormals(Vertex[][] vertices) {
        Vertex[][] newVertices = new Vertex[vertices.length][];
        List<Vertex> vertexList = new ArrayList<>();

        //extract the vertices into a list
        for (int i = 0; i < vertices.length; i++) {
            Vertex[] face = vertices[i];
            newVertices[i] = new Vertex[face.length];

            for (int j = 0; j < face.length; j++) {
                Vertex vertex = face[j];
                Vertex newVertex = vertex.duplicate();
                newVertices[i][j] = newVertex;
            }

            //triangulate because the normal calculation is based on triangles
            vertexList.addAll(VertexHelper.triangulate(new ArrayList<>(List.of(newVertices[i]))));
        }

        //smooth normals
        VertexHelper.calculateFlatNormals(vertexList);
        VertexHelper.smoothNormals(vertexList, 45f);

        //new vertices will update with the same references as the vertexList, so just return it
        return newVertices;
    }

    public void renderDebugNormals(MatrixStack matrices) {
        int c = 0;
        for (Vertex[] v : vertices)
            for (Vertex vertex : v)
                renderNormal(matrices, vertex, c++);
    }

    private static void renderNormal(MatrixStack matrices, Vertex vertex, int i) {
        Vector3f p0 = vertex.getPos();
        Vector3f p1 = vertex.getNormal().mul(0.5f, new Vector3f()).add(p0);
        VertexConsumer.WORLD_MAIN.consume(GeometryHelper.line(matrices, p0.x, p0.y, p0.z, p1.x, p1.y, p1.z, 0.05f, false, Colors.RAINBOW[i % Colors.RAINBOW.length].rgb + (0xFF << 24)));
    }
}
