package cn.veryai.arcreactor.mapper.typehandler;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;

/** Bound explicitly to comma-separated IDs in mapper XML; IDs cannot contain commas. */
public class StringSetCsvTypeHandler extends BaseTypeHandler<Set<String>> {
    @Override
    public void setNonNullParameter(PreparedStatement statement, int index,
                                    Set<String> value, JdbcType jdbcType) throws SQLException {
        for (String item : value) {
            if (item == null || item.isBlank() || item.contains(",")) {
                throw new SQLException("Comma-separated IDs must be nonblank and cannot contain commas");
            }
        }
        statement.setString(index, String.join(",", new TreeSet<>(value)));
    }

    @Override
    public Set<String> getNullableResult(ResultSet result, String column) throws SQLException {
        return decode(result.getString(column));
    }

    @Override
    public Set<String> getNullableResult(ResultSet result, int column) throws SQLException {
        return decode(result.getString(column));
    }

    @Override
    public Set<String> getNullableResult(CallableStatement statement, int column) throws SQLException {
        return decode(statement.getString(column));
    }

    private Set<String> decode(String value) {
        return value == null || value.isEmpty()
                ? new HashSet<>(0) : new HashSet<>(Arrays.asList(value.split(",", -1)));
    }
}
