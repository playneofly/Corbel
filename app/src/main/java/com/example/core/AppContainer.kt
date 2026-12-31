package com.example.core

import android.content.Context
import com.example.data.ai.AiProviderRegistry
import com.example.data.db.CorbelDatabase
import com.example.data.files.ProjectFileManager
import com.example.data.github.GitHubApiClient
import com.example.data.repository.ChatRepository
import com.example.data.repository.GitHubRepository
import com.example.data.repository.ProjectRepository
import com.example.data.repository.ProviderRepository
import com.example.data.security.SecretStore
import com.example.domain.ai.AiToolLoopUseCase
import com.example.domain.build.BuildRunner
import com.example.domain.build.UnimplementedBuildRunner
import java.io.File

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: CorbelDatabase = CorbelDatabase.getInstance(appContext)
    val secretStore: SecretStore = SecretStore(appContext)
    val fileManager: ProjectFileManager = ProjectFileManager(File(appContext.filesDir, "projects"))
    val aiProviderRegistry: AiProviderRegistry = AiProviderRegistry()
    val gitHubApiClient: GitHubApiClient = GitHubApiClient(AiProviderRegistry.defaultHttpClient())
    val buildRunner: BuildRunner = UnimplementedBuildRunner()

    val providerRepository: ProviderRepository = ProviderRepository(
        dao = database.providerConfigDao(),
        secretStore = secretStore,
        registry = aiProviderRegistry
    )

    val projectRepository: ProjectRepository = ProjectRepository(
        projectDao = database.projectDao(),
        historyDao = database.historyDao(),
        fileManager = fileManager
    )

    val chatRepository: ChatRepository = ChatRepository(
        chatDao = database.chatDao()
    )

    val gitHubRepository: GitHubRepository = GitHubRepository(
        apiClient = gitHubApiClient,
        secretStore = secretStore,
        projectDao = database.projectDao(),
        gitSnapshotDao = database.gitSnapshotDao(),
        projectRepository = projectRepository,
        fileManager = fileManager
    )

    val toolLoopUseCase: AiToolLoopUseCase = AiToolLoopUseCase(
        fileManager = fileManager,
        onRecordHistory = { entry -> projectRepository.recordHistory(entry) }
    )
}
