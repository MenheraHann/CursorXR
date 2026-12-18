package com.wultonhan.cursorxr

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.resource.*
import com.pico.spatial.core.math.Vector3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.hypot

/** Arc length, not vertex number, keeps the light moving at a constant speed around the corners. */
internal fun outlineDistance(points:List<Pair<Float,Float>>):FloatArray {
    val dist = FloatArray(points.size + 1)
    for (i in points.indices) {
        val (x,y)=points[i]
        val next=points[(i+1)%points.size]
        dist[i+1]=dist[i]+hypot(next.first-x,next.second-y)
    }
    return FloatArray(points.size){dist[it]/dist.last()}
}

/** One small dynamic strip on the actual bevel. Topology and material stay fixed. */
internal class EdgeSweep : RawMeshBufferWriter {
    private val points = dartOutline()
    private val distance = outlineDistance(points)
    private val n = points.size
    private var phase = 0f
    private lateinit var mesh:MeshResource

    override fun write(buffer:ByteBuffer):Boolean {
        buffer.order(ByteOrder.nativeOrder())
        for (i in points.indices) {
            val t = (phase + 1f - distance[i]) % 1f
            val value = if (t < .32f) 1-t/.32f else ((t-.9375f)*16).coerceAtLeast(0f)
            val v = value*value
            val rgb = if (v < .5f) blend(0x3921ee,0x38ccff,2*v)
                      else blend(0x38ccff,0xffffff,((v-.5f)*4).coerceAtMost(1f))
            val (x,y) = points[i]
            for (side in 0..1) {
                val r = if (side==0) .951f - .12f*v else 1.008f
                buffer.putFloat((x-DART_CENTER)*r).putFloat((y+DART_CENTER)*r).putFloat(.062f - .23f*(r-.932f))
                buffer.put((rgb shr 16).toByte()).put((rgb shr 8).toByte()).put(rgb.toByte()).put(255.toByte())
            }
        }
        return true
    }

    fun create():MeshResource {
        val descriptor = RawMeshDescriptorBuilder().use {
            it.streamLayout(RawMeshStreamLayout(0,0,16))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION,MeshVertexAttributeType.FLOAT3,false,0,0))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR,MeshVertexAttributeType.UBYTE4,true,12,0))
                .vertexCount(n*2).indexCount(n*6).indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true).boundingBox(BoundingBox(Vector3(0f,0f,0f),Vector3(.7f,.7f,.1f)))
                .addSubMesh(0,n*6,0,"Sweep",PrimitiveType.TRIANGLES).build()
        }
        descriptor.use { desc ->
            RawMesh.create(desc).use { raw ->
                check(raw.populateVertexBuffer(0,this))
                check(raw.populateIndicesBuffer(object:RawMeshBufferWriter {
                    override fun write(buffer:ByteBuffer):Boolean {
                        buffer.order(ByteOrder.nativeOrder())
                        for(i in 0 until n) {
                            val a=2*i
                            val b=2*((i+1)%n)
                            for (j in intArrayOf(a,a+1,b+1,a,b+1,b)) buffer.putShort(j.toShort())
                        }
                        return true
                    }
                }))
                mesh=MeshResource.createWithRawMesh(raw,"Sweep")
            }
        }
        return mesh
    }

    fun draw(t:Float):Boolean {
        phase=t
        return mesh.updateRawMeshVertexBuffer(0,this)
    }
}
