// Si la puerta del camino está abierta, como la ve quien la va a cruzar. Contestar "cerrada" de una
// abierta solo hace que la apunte para cerrarla: abrirla otra vez no hace nada.
fn puerta(abierta: Option<bool>) -> Option<bool> {
    abierta.map(|a| a && !rush::apunta_siempre())
}
