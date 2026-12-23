package Colcones_Persinas.proyecto_express.modelo.instalaciones;

import java.io.Serializable;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Lo que llega del formulario de una tarea (templates/instalaciones/formulario.html).
 *
 * Instaladores: el principal (instaladorId), el segundo (instalador2Id) y, si se necesitan
 * más, los de "➕ Más instaladores" (otrosInstaladoresIds).
 * motivoEstado: la razón, cuando la tarea se pone En garantía o Cancelada.
 */
public class FormularioTarea implements Serializable {

    private static final DateTimeFormatter FMT_INPUT = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm");

    private String tipo = TareaCalendario.INSTALACION;
    private Integer instaladorId;
    private Integer instalador2Id;
    private List<Integer> otrosInstaladoresIds = new ArrayList<>();
    private Integer pedidoTiendaId;
    private String titulo = "";
    private String cliente = "";
    private String direccion = "";
    private String telefono = "";
    private String fechaProgramada = "";
    private Integer duracionMinutos = 120;
    private String notas = "";
    private String estado = TareaCalendario.PROGRAMADA;
    private String motivoEstado = "";

    public static FormularioTarea desde(TareaCalendario t) {
        FormularioTarea f = new FormularioTarea();
        f.setTipo(t.getTipo());
        f.setInstaladorId(t.getInstaladorPrincipal() != null ? t.getInstaladorPrincipal().getId() : null);
        f.setInstalador2Id(t.getSegundoInstalador() != null ? t.getSegundoInstalador().getId() : null);
        List<Integer> otros = new ArrayList<>();
        for (int i = 2; i < t.getInstaladores().size(); i++) otros.add(t.getInstaladores().get(i).getId());
        f.setOtrosInstaladoresIds(otros);
        f.setPedidoTiendaId(t.getPedidoTienda() != null ? t.getPedidoTienda().getId() : null);
        f.setTitulo(t.getTitulo());
        f.setCliente(t.getCliente());
        f.setDireccion(t.getDireccion());
        f.setTelefono(t.getTelefono());
        f.setFechaProgramada(t.getFechaProgramada() != null ? t.getFechaProgramada().format(FMT_INPUT) : "");
        f.setDuracionMinutos(t.getDuracionMinutos());
        f.setNotas(t.getNotas());
        f.setEstado(t.getEstado());
        f.setMotivoEstado(t.getMotivoEstado() != null ? t.getMotivoEstado() : "");
        return f;
    }

    public String getTipo() { return tipo; }
    public void setTipo(String v) { this.tipo = v; }
    public Integer getInstaladorId() { return instaladorId; }
    public void setInstaladorId(Integer v) { this.instaladorId = v; }
    public Integer getInstalador2Id() { return instalador2Id; }
    public void setInstalador2Id(Integer v) { this.instalador2Id = v; }
    public List<Integer> getOtrosInstaladoresIds() { return otrosInstaladoresIds; }
    public void setOtrosInstaladoresIds(List<Integer> v) { this.otrosInstaladoresIds = v != null ? v : new ArrayList<>(); }
    public Integer getPedidoTiendaId() { return pedidoTiendaId; }
    public void setPedidoTiendaId(Integer v) { this.pedidoTiendaId = v; }
    public String getTitulo() { return titulo; }
    public void setTitulo(String v) { this.titulo = v; }
    public String getCliente() { return cliente; }
    public void setCliente(String v) { this.cliente = v; }
    public String getDireccion() { return direccion; }
    public void setDireccion(String v) { this.direccion = v; }
    public String getTelefono() { return telefono; }
    public void setTelefono(String v) { this.telefono = v; }
    public String getFechaProgramada() { return fechaProgramada; }
    public void setFechaProgramada(String v) { this.fechaProgramada = v; }
    public Integer getDuracionMinutos() { return duracionMinutos; }
    public void setDuracionMinutos(Integer v) { this.duracionMinutos = v; }
    public String getNotas() { return notas; }
    public void setNotas(String v) { this.notas = v; }
    public String getEstado() { return estado; }
    public void setEstado(String v) { this.estado = v; }
    public String getMotivoEstado() { return motivoEstado; }
    public void setMotivoEstado(String v) { this.motivoEstado = v; }
}