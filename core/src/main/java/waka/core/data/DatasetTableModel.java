package waka.core.data;

/**
 * Read-only, random-access view over dataset cells by {@code (rowIndex, columnIndex)}.
 *
 * <p>Designed so virtualized UI tables can read visible cells without materializing all rows into
 * JavaFX objects up front.
 */
public interface DatasetTableModel {

    int rowCount();

    int columnCount();

    String columnName(int columnIndex);

    AttributeType columnType(int columnIndex);

    String cellText(int rowIndex, int columnIndex);

    double numericValue(int rowIndex, int columnIndex);

    int classValueIndex(int rowIndex);

    boolean isMissing(int rowIndex, int columnIndex);
}
