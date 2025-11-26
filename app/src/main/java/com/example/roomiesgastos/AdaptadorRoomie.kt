package com.example.roomiesgastos

import android.graphics.Color
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.roomiesgastos.databinding.ItemRoomieBinding
import java.text.NumberFormat

data class RoomiePago(
    val uid: String,
    val nombre: String,
    val monto: Double,
    val status: String   // "PENDING", "REQUESTED", "PAID"
) {
    val pagado: Boolean
        get() = status == "PAID"
}

class AdaptadorRoomie(
    private val onClick: (RoomiePago) -> Unit
) : RecyclerView.Adapter<AdaptadorRoomie.VH>() {

    private val datos = mutableListOf<RoomiePago>()
    private val formato = NumberFormat.getCurrencyInstance()

    fun enviar(nuevos: List<RoomiePago>) {
        datos.clear()
        datos.addAll(nuevos)
        notifyDataSetChanged()
    }

    inner class VH(val vb: ItemRoomieBinding) : RecyclerView.ViewHolder(vb.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val vb = ItemRoomieBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(vb)
    }

    override fun onBindViewHolder(holder: VH, position: Int) {
        val item = datos[position]

        holder.vb.nombreRoomie.text = item.nombre
        holder.vb.montoRoomie.text = formato.format(item.monto)

        // Mostrar texto y color según status
        when (item.status) {
            "PAID" -> {
                holder.vb.estatusRoomie.text = "PAGADO ✅"
                holder.vb.estatusRoomie.setTextColor(Color.parseColor("#16A34A")) // verde
            }
            "REQUESTED" -> {
                holder.vb.estatusRoomie.text = "SOLICITADO 🔔"
                holder.vb.estatusRoomie.setTextColor(Color.parseColor("#F97316")) // naranja
            }
            else -> { // "PENDING" u otro
                holder.vb.estatusRoomie.text = "PENDIENTE ⏳"
                holder.vb.estatusRoomie.setTextColor(Color.parseColor("#EF4444")) // rojo
            }
        }

        holder.itemView.setOnClickListener { onClick(item) }
    }

    override fun getItemCount(): Int = datos.size
}
