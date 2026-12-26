package in.forgesoft.forgeboard.repo;

import in.forgesoft.forgeboard.domain.BoardColumn;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public interface ColumnRepository extends JpaRepository<BoardColumn, Long> {
    @Query("select c from BoardColumn c where c.boardId = :boardId order by c.position, c.id")
    List<BoardColumn> findByBoardIdOrderByPosition(@Param("boardId") Long boardId);

    @Query("select c from BoardColumn c where c.boardId in :boardIds order by c.position, c.id")
    List<BoardColumn> findByBoardIds(@Param("boardIds") Collection<Long> boardIds);

    /**
     * Groups whose tasks count as done: the last group of each board, and any group named like "Done".
     * A board's only group is not a finish line, so there the name alone decides.
     */
    default Set<Long> doneIds(Collection<Long> boardIds) {
        Set<Long> done = new HashSet<>();
        if (boardIds.isEmpty()) return done;
        Map<Long, BoardColumn> last = new HashMap<>();
        Set<Long> severalGroups = new HashSet<>();
        for (BoardColumn column : findByBoardIds(boardIds)) {
            if (column.hasDoneName()) done.add(column.getId());
            if (last.put(column.getBoardId(), column) != null) severalGroups.add(column.getBoardId());
        }
        severalGroups.forEach(board -> done.add(last.get(board).getId()));
        return done;
    }

    default boolean isDone(Long columnId) {
        return columnId != null && findById(columnId)
                .filter(column -> doneIds(List.of(column.getBoardId())).contains(columnId)).isPresent();
    }
}
