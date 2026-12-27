package app.luma.busqueda;

/** Lo que Luma le pide al complemento. Solo entran píxeles o una frase y solo salen 768 números de 8 bits (null si no se pudo). */
interface IBusqueda {
    /** Cambia cuando cambia el modelo: lo guardado con otro no vale. */
    int modelo();
    /** Una foto de 256 × 256 píxeles ARGB, fila a fila. */
    byte[] foto(in int[] pixeles);
    byte[] texto(String frase);
}
