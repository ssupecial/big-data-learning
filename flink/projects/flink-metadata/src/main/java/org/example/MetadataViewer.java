package org.example;

import org.apache.flink.runtime.checkpoint.Checkpoints;
import org.apache.flink.runtime.checkpoint.OperatorState;
import org.apache.flink.runtime.checkpoint.metadata.CheckpointMetadata;
import org.apache.flink.runtime.state.KeyedStateHandle;
import org.apache.flink.runtime.state.KeyGroupsStateHandle;
import org.apache.flink.runtime.state.OperatorStateHandle;
import org.apache.flink.runtime.state.StreamStateHandle;

import java.io.DataInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Collection;

public class MetadataViewer {
    public static void main(String[] args) {
        // 분석하고 싶은 _metadata 파일 경로로 수정하세요 (ex. /tmp/flink-checkpoints/chk-<N>/_metadata)
        String METADATA_PATH = "/tmp/flink-example/flink-checkpoints/02555af418cd982c64eb84dbe3505606/chk-6/_metadata";

        System.out.println("Reading metadata from: " + METADATA_PATH);

        try (DataInputStream stream = new DataInputStream(new FileInputStream(METADATA_PATH))) {

            // 1. 메타데이터 로드
            CheckpointMetadata metadata = Checkpoints.loadCheckpointMetadata(
                    stream,
                    Thread.currentThread().getContextClassLoader(),
                    METADATA_PATH
            );

            System.out.println("========================================");
            System.out.println(" [Checkpoint ID]: " + metadata.getCheckpointId());
            System.out.println(" [Master States]: " + metadata.getMasterStates());
            System.out.println("========================================");

            // 2. 오퍼레이터별 상태 순회
            for (OperatorState operatorState : metadata.getOperatorStates()) {
                System.out.println("\n------------------------------------------------------------");
                System.out.println("[Operator ID]: " + operatorState.getOperatorID());
                System.out.println(" - Parallelism: " + operatorState.getParallelism());
                System.out.println(" - Max Parallelism: " + operatorState.getMaxParallelism());
                System.out.println("------------------------------------------------------------");

                // 3. Subtask(병렬 태스크)별 상태 상세 조회
                operatorState.getSubtaskStates().forEach((subtaskId, subtaskState) -> {
                    System.out.println("\n  >>> Subtask Index: " + subtaskId);
                    System.out.println("      (Total Size: " + subtaskState.getStateSize() + " bytes)");

                    // 3-1. Managed Keyed State (우리가 사용한 ValueState가 여기 들어감)
                    printKeyedState("Managed Keyed", subtaskState.getManagedKeyedState());

                    // 3-2. Raw Keyed State (사용자가 직접 직렬화한 경우)
                    printKeyedState("Raw Keyed", subtaskState.getRawKeyedState());

                    // 3-3. Managed Operator State (ListState 등)
                    printOperatorState("Managed Operator", subtaskState.getManagedOperatorState());

                    // 3-4. Raw Operator State
                    printOperatorState("Raw Operator", subtaskState.getRawOperatorState());
                });
            }

        } catch (IOException e) {
            System.err.println("파일을 읽는 중 에러 발생: " + e.getMessage());
            e.printStackTrace();
        }
    }

    // Keyed State (KeyBy 이후 사용되는 상태) 정보 출력
    private static void printKeyedState(String type, Collection<? extends KeyedStateHandle> handles) {
        if (handles.isEmpty()) return;

        System.out.println("      [" + type + " State]");
        for (KeyedStateHandle handle : handles) {
            System.out.println("        - KeyGroupRange: " + handle.getKeyGroupRange());

            // KeyGroupsStateHandle로 캐스팅 가능하면 파일 경로 확인 가능
            if (handle instanceof KeyGroupsStateHandle) {
                KeyGroupsStateHandle groupsHandle = (KeyGroupsStateHandle) handle;
                StreamStateHandle streamHandle = groupsHandle.getDelegateStateHandle();

                // 여기서 실제 물리 파일 경로(UUID)를 확인할 수 있음
                if (streamHandle != null) {
                    System.out.println("        - Physical File: " + streamHandle.getStreamStateHandleID());
                }
            } else {
                System.out.println("        - Handle Info: " + handle);
            }
            System.out.println("        - State Size: " + handle.getStateSize() + " bytes");
        }
    }

    // Operator State (Kafka Source Offset, ListState 등) 정보 출력
    private static void printOperatorState(String type, Collection<? extends OperatorStateHandle> handles) {
        if (handles.isEmpty()) return;

        System.out.println("      [" + type + " State]");
        for (OperatorStateHandle handle : handles) {
            StreamStateHandle streamHandle = handle.getDelegateStateHandle();
            if (streamHandle != null) {
                System.out.println("        - Physical File: " + streamHandle.getStreamStateHandleID());
            }
            System.out.println("        - State Size: " + handle.getStateSize() + " bytes");
            System.out.println("        - Handle Info: " + handle);
        }
    }
}