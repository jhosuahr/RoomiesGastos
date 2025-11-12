package com.example.roomiesgastos

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.example.roomiesgastos.databinding.ItemCasaBinding

class CasaAdapter(
    private val onClickUnirse: (CasaUI) -> Unit
) : RecyclerView.Adapter<CasaAdapter.VH>() {

    private val datos = mutableListOf<CasaUI>()

    fun enviar(nuevos: List<CasaUI>) {
        datos.clear()
        datos.addAll(nuevos)
        notifyDataSetChanged()
    }

    inner class VH(val vb: ItemCasaBinding) : RecyclerView.ViewHolder(vb.root) {
        fun bind(item: CasaUI) {
            vb.txtNombre.text = item.name
            vb.txtCodigo.text = "Código: ${item.inviteCode}"
            vb.btnUnirse.setOnClickListener { onClickUnirse(item) }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
        val vb = ItemCasaBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return VH(vb)
    }

    override fun onBindViewHolder(holder: VH, position: Int) = holder.bind(datos[position])
    override fun getItemCount() = datos.size
}
